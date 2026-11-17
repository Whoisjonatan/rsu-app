package com.example.rsu_app.tracking;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;

import com.example.rsu_app.R;
import com.example.rsu_app.TrackingActivity;
import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.pathPoint;
import com.example.rsu_app.model.pathsRequest;
import com.example.rsu_app.model.pathsResponse;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.sessionManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Registra la ubicación del vehículo cada 5 segundos mientras el recorrido
 * está en curso, aunque el conductor salga de la app o apague la pantalla
 * (servicio en primer plano con notificación fija).
 *
 * En cada ciclo toma la última ubicación del GPS y solo la guarda si está a
 * más de {@link TrackingStore#getMinDistance()} metros del último punto: con
 * el camión detenido en un semáforo el GPS sigue dando "casi" el mismo lugar,
 * y esos puntos repetidos no se registran. El servidor vuelve a validar lo
 * mismo antes de guardar.
 */
public class TrackingService extends Service implements LocationListener {

    public static final String EXTRA_ROUTE_ID = "route_id";
    public static final long INTERVAL_MS = 5000;

    private static final String PREFS = "rsu_tracking";
    private static final String KEY_ROUTE = "route_id";
    private static final String CHANNEL = "route_tracking";
    private static final int NOTIFICATION_ID = 1001;
    /** Una ubicación con más error que esto (metros) no se guarda. */
    private static final float MAX_ACCURACY_M = 50f;
    /** Una ubicación más vieja que esto ya no representa dónde está el vehículo. */
    private static final long MAX_FIX_AGE_MS = 20_000;
    private static final int BATCH = 100;

    private static boolean running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TrackingStore store = TrackingStore.get();
    private LocationManager locationManager;
    private Call<pathsResponse> inFlight;
    private int routeId;
    private String bearer;
    private boolean updatesRequested;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            sample();
            flush();
            handler.postDelayed(this, INTERVAL_MS);
        }
    };

    // ---------------------------------------------------------------- API estática

    /** Inicia (o retoma) el registro de ubicación del recorrido. */
    public static void start(Context ctx, int routeId) {
        ctx.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(KEY_ROUTE, routeId).apply();
        Intent intent = new Intent(ctx, TrackingService.class).putExtra(EXTRA_ROUTE_ID, routeId);
        ContextCompat.startForegroundService(ctx, intent);
    }

    /** Detiene el registro (al finalizar el recorrido o cerrar sesión). */
    public static void stop(Context ctx) {
        ctx.getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(KEY_ROUTE).apply();
        ctx.stopService(new Intent(ctx, TrackingService.class));
    }

    /** Recorrido que se está registrando, o 0. */
    public static int activeRoute(Context ctx) {
        return ctx.getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_ROUTE, 0);
    }

    public static boolean isRunning() {
        return running;
    }

    public static boolean hasPermission(Context ctx) {
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean isLocationEnabled(Context ctx) {
        LocationManager lm = (LocationManager) ctx.getSystemService(LOCATION_SERVICE);
        return lm != null && LocationManagerCompat.isLocationEnabled(lm);
    }

    /** Hora del punto en la zona del servidor (Lima), sin depender de la zona del teléfono. */
    static String timestamp() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("America/Lima"));
        return f.format(new Date());
    }

    // ---------------------------------------------------------------- Ciclo de vida

    @Override
    public void onCreate() {
        super.onCreate();
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        int id = intent != null ? intent.getIntExtra(EXTRA_ROUTE_ID, 0) : 0;
        if (id == 0) id = activeRoute(this); // Reinicio del sistema tras matar el proceso.
        String token = new sessionManager(this).getToken();

        if (id == 0 || token == null || !hasPermission(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, buildNotification(id), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(NOTIFICATION_ID, buildNotification(id));
            }
        } catch (RuntimeException e) {
            // Sin permiso o iniciado desde segundo plano: no se puede registrar.
            stopSelf();
            return START_NOT_STICKY;
        }

        running = true;
        routeId = id;
        bearer = "Bearer " + token;
        if (store.getRouteId() != id) store.reset(id);

        requestUpdates();
        handler.removeCallbacks(tick);
        handler.post(tick);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(tick);
        if (inFlight != null) inFlight.cancel();
        if (updatesRequested) {
            try {
                locationManager.removeUpdates(this);
            } catch (SecurityException ignored) {
            }
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------------------------------------------------------------- Ubicación

    private void requestUpdates() {
        if (updatesRequested || locationManager == null) return;
        try {
            // GPS para la precisión; red como respaldo bajo techo o al arrancar.
            if (locationManager.getAllProviders().contains(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 0, this, Looper.getMainLooper());
            }
            if (locationManager.getAllProviders().contains(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000, 0, this, Looper.getMainLooper());
            }
            updatesRequested = true;

            Location last = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (last != null && ageMs(last) < MAX_FIX_AGE_MS) store.setCurrent(last);
        } catch (SecurityException e) {
            store.setState(TrackingStore.State.GPS_OFF);
        }
    }

    @Override
    public void onLocationChanged(@NonNull Location location) {
        Location current = store.getCurrent();
        // Se prefiere la más precisa; una de red solo reemplaza a una de GPS si esta ya envejeció.
        boolean better = current == null
                || ageMs(current) > 10_000
                || LocationManager.GPS_PROVIDER.equals(location.getProvider())
                || (location.hasAccuracy() && current.hasAccuracy() && location.getAccuracy() <= current.getAccuracy());
        if (better) store.setCurrent(location);
    }

    @Override
    public void onProviderEnabled(@NonNull String provider) {
        if (store.getState() == TrackingStore.State.GPS_OFF) store.setState(TrackingStore.State.WAITING_FIX);
    }

    @Override
    public void onProviderDisabled(@NonNull String provider) {
        if (!isLocationEnabled(this)) store.setState(TrackingStore.State.GPS_OFF);
    }

    // Requerido en Android 7–10, donde estos métodos aún no tienen implementación por defecto.
    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {}

    private static long ageMs(Location l) {
        return (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000;
    }

    /** Un ciclo de 5 s: decide si la ubicación actual se guarda o se descarta. */
    private void sample() {
        if (store.getState() == TrackingStore.State.ENDED) return;

        Location loc = store.getCurrent();
        if (!isLocationEnabled(this)) {
            store.setState(TrackingStore.State.GPS_OFF);
            return;
        }
        if (loc == null || ageMs(loc) > MAX_FIX_AGE_MS) {
            store.setState(TrackingStore.State.WAITING_FIX);
            return;
        }
        if (loc.hasAccuracy() && loc.getAccuracy() > MAX_ACCURACY_M) {
            store.setState(TrackingStore.State.WEAK_SIGNAL);
            return;
        }

        double[] last = store.lastPoint();
        if (last != null) {
            float[] distance = new float[1];
            Location.distanceBetween(last[0], last[1], loc.getLatitude(), loc.getLongitude(), distance);
            if (distance[0] < store.getMinDistance()) {
                // Misma ubicación que el último punto: el vehículo está detenido.
                store.setState(TrackingStore.State.STILL);
                return;
            }
        }

        store.accept(new pathPoint(loc.getLatitude(), loc.getLongitude(), timestamp()));
    }

    // ---------------------------------------------------------------- Envío

    /** Envía al servidor los puntos pendientes, de a un lote a la vez. */
    private void flush() {
        List<pathPoint> pending = store.getPending();
        if (inFlight != null || pending.isEmpty()) return;

        final List<pathPoint> batch = new ArrayList<>(pending.subList(0, Math.min(BATCH, pending.size())));
        inFlight = apiClient.getService().sendPaths(bearer, routeId, new pathsRequest(batch));
        inFlight.enqueue(new Callback<pathsResponse>() {
            @Override
            public void onResponse(Call<pathsResponse> call, Response<pathsResponse> response) {
                inFlight = null;
                int code = response.code();
                if (response.isSuccessful()) {
                    store.sent(batch.size());
                } else if (code == 409 || code == 404) {
                    // Lo finalizaron o bloquearon desde el panel.
                    store.end(apiErrors.message(response, "El recorrido ya no está en curso."));
                    stopTracking();
                } else if (code == 401 || code == 403) {
                    store.end("Tu sesión expiró. Vuelve a ingresar.");
                    stopTracking();
                } else if (code == 422) {
                    store.sent(batch.size()); // Datos inválidos: reintentar no los arregla.
                } else {
                    store.setOffline(true);
                }
            }

            @Override
            public void onFailure(Call<pathsResponse> call, Throwable t) {
                inFlight = null;
                if (!call.isCanceled()) store.setOffline(true);
            }
        });
    }

    private void stopTracking() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(KEY_ROUTE).apply();
        stopSelf();
    }

    // ---------------------------------------------------------------- Notificación

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL, "Recorrido en curso", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Aviso fijo mientras se registra la ubicación del recorrido.");
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    private Notification buildNotification(int id) {
        Intent open = new Intent(this, TrackingActivity.class)
                .putExtra(TrackingActivity.EXTRA_ROUTE_ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_truck_small)
                .setColor(ContextCompat.getColor(this, R.color.brand_600))
                .setContentTitle("Recorrido en curso")
                .setContentText("Registrando la ubicación del vehículo cada 5 segundos")
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }
}
