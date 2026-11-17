package com.example.rsu_app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.ColorRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.trackingResponse;
import com.example.rsu_app.model.trackingRoute;
import com.example.rsu_app.tracking.TrackingService;
import com.example.rsu_app.tracking.TrackingStore;
import com.example.rsu_app.util.dialogs;
import com.example.rsu_app.util.sessionManager;
import com.example.rsu_app.util.ui;

import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.CustomZoomButtonsController;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Recorrido en curso: mapa con el trayecto registrado, posición actual del
 * vehículo, estado del registro GPS (cada 5 s) y tiempo transcurrido. El
 * registro lo hace {@link TrackingService}; esta pantalla solo lo muestra, así
 * que salir de ella no detiene el recorrido. El botón rojo lleva a finalizarlo.
 */
public class TrackingActivity extends AppCompatActivity implements TrackingStore.Listener {

    public static final String EXTRA_ROUTE_ID = "route_id";

    /** Centro por defecto mientras llega la primera ubicación (Chiclayo). */
    private static final GeoPoint DEFAULT_CENTER = new GeoPoint(-6.7714, -79.8409);

    private final TrackingStore store = TrackingStore.get();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private sessionManager session;
    private int routeId;
    private Call<trackingResponse> pending;
    private boolean loaded;

    private MapView map;
    private Polyline line;
    private Marker startMarker, currentMarker;
    private int drawnPoints = -1;
    /** El mapa sigue al vehículo hasta que el conductor lo mueve con el dedo. */
    private boolean follow = true;
    private boolean centeredOnce;

    // Cronómetro: segundos que dio el servidor + lo que pasó desde esa respuesta.
    private long baseElapsed = -1;
    private long baseAt;
    private AlertDialog endedDialog;

    private final Runnable clock = new Runnable() {
        @Override
        public void run() {
            renderElapsed();
            handler.postDelayed(this, 1000);
        }
    };

    private final ActivityResultLauncher<String[]> permissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), this::onPermissionResult);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // El mapa llega hasta arriba: iconos oscuros en la barra de estado.
        EdgeToEdge.enable(this,
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        session = new sessionManager(this);
        routeId = getIntent().getIntExtra(EXTRA_ROUTE_ID, 0);
        if (routeId == 0) routeId = TrackingService.activeRoute(this);
        if (!session.isLoggedIn() || routeId == 0) {
            finish();
            return;
        }

        // osmdroid: identificarse ante los servidores de OpenStreetMap y guardar caché de mosaicos.
        Configuration.getInstance().load(this, getSharedPreferences("osmdroid", MODE_PRIVATE));
        Configuration.getInstance().setUserAgentValue(getPackageName());

        setContentView(R.layout.activity_tracking);
        applyInsets();
        setupMap();

        findViewById(R.id.btnBack).setOnClickListener(v -> goBack());
        findViewById(R.id.btnStop).setOnClickListener(v -> openFinish());
        findViewById(R.id.btnLocate).setOnClickListener(v -> {
            follow = true;
            centerOnVehicle(true);
        });

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                goBack();
            }
        });

        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        map.onResume();
        store.addListener(this);
        handler.post(clock);
        if (loaded) ensureTracking();
        onTrackingChanged();
    }

    @Override
    protected void onPause() {
        store.removeListener(this);
        handler.removeCallbacks(clock);
        map.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (pending != null) pending.cancel();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- Datos

    private void load() {
        if (pending != null) pending.cancel();
        pending = apiClient.getService().route("Bearer " + session.getToken(), routeId);
        pending.enqueue(new Callback<trackingResponse>() {
            @Override
            public void onResponse(Call<trackingResponse> call, Response<trackingResponse> response) {
                findViewById(R.id.progress).setVisibility(View.GONE);
                if (response.code() == 401 || response.code() == 403) {
                    sessionExpired();
                    return;
                }
                if (response.code() == 404) {
                    TrackingService.stop(TrackingActivity.this);
                    Toast.makeText(TrackingActivity.this, "Este recorrido ya no está disponible.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    retryLater("El servidor respondió con un error (" + response.code() + ").");
                    return;
                }
                render(response.body().data);
            }

            @Override
            public void onFailure(Call<trackingResponse> call, Throwable t) {
                if (call.isCanceled()) return;
                findViewById(R.id.progress).setVisibility(View.GONE);
                retryLater("Sin conexión con el servidor. El recorrido se sigue registrando.");
            }
        });
    }

    /** Sin datos del servidor el GPS igual sigue; se reintenta en unos segundos. */
    private void retryLater(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        if (TrackingService.activeRoute(this) == routeId) ensureTracking();
        handler.postDelayed(this::load, 8000);
    }

    private void render(trackingRoute r) {
        if (!"iniciado".equals(r.status)) {
            // Lo finalizaron (o nunca inició): no hay nada que registrar.
            if (TrackingService.activeRoute(this) == routeId) TrackingService.stop(this);
            Toast.makeText(this, "finalizado".equals(r.status)
                    ? "Este recorrido ya fue finalizado."
                    : "Este recorrido no está en curso.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        loaded = true;
        List<String> subtitle = new ArrayList<>();
        if (!ui.isBlank(r.code)) subtitle.add(r.code);
        if (!ui.isBlank(r.zone)) subtitle.add(r.zone);
        ((TextView) findViewById(R.id.tvSubtitle)).setText(android.text.TextUtils.join(" · ", subtitle));

        String vehicle = vehicleLabel(r);
        if (r.vehicle != null && !ui.isBlank(r.vehicle.plate) && !r.vehicle.plate.equals(vehicle)) {
            vehicle = r.vehicle.plate + " · " + vehicle;
        }
        ((TextView) findViewById(R.id.tvVehicle)).setText(vehicle);

        TextView helpers = findViewById(R.id.tvHelpers);
        if (r.helpers == null || r.helpers.isEmpty()) {
            helpers.setText("Sin ayudantes");
        } else {
            List<String> names = new ArrayList<>();
            for (String n : r.helpers) names.add(ui.prettyName(n));
            helpers.setText(android.text.TextUtils.join(", ", names));
        }

        baseElapsed = r.elapsed_seconds;
        baseAt = SystemClock.elapsedRealtime();
        renderElapsed();

        store.seed(routeId, r.paths, r.min_distance);
        ensureTracking();
    }

    static String vehicleLabel(trackingRoute r) {
        if (r.vehicle == null) return "—";
        if (!ui.isBlank(r.vehicle.name)) return r.vehicle.name;
        if (!ui.isBlank(r.vehicle.code)) return r.vehicle.code;
        return r.vehicle.plate;
    }

    // ---------------------------------------------------------------- Registro GPS

    /** El servicio debe estar corriendo para este recorrido (pudo morir o no haberse iniciado). */
    private void ensureTracking() {
        if (!TrackingService.hasPermission(this)) {
            requestPermissions();
            return;
        }
        if (!TrackingService.isRunning() || TrackingService.activeRoute(this) != routeId) {
            TrackingService.start(this, routeId);
        }
    }

    private void requestPermissions() {
        List<String> perms = new ArrayList<>();
        perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        permissionLauncher.launch(perms.toArray(new String[0]));
    }

    private void onPermissionResult(Map<String, Boolean> result) {
        if (TrackingService.hasPermission(this)) {
            TrackingService.start(this, routeId);
            return;
        }
        dialogs.confirm(this, R.drawable.ic_map_pin, R.color.red_600,
                "Se necesita tu ubicación",
                "Sin permiso de ubicación no se puede registrar el recorrido. Actívalo en los ajustes de la aplicación.",
                "Abrir ajustes", "Ahora no",
                () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null))));
    }

    // ---------------------------------------------------------------- Mapa

    @SuppressLint("ClickableViewAccessibility")
    private void setupMap() {
        map = findViewById(R.id.map);
        map.setTileSource(TileSourceFactory.MAPNIK);
        map.setMultiTouchControls(true);
        map.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.NEVER);
        map.setMinZoomLevel(5.0);
        map.setMaxZoomLevel(19.0);
        map.getController().setZoom(13.0);
        map.getController().setCenter(DEFAULT_CENTER);
        map.setTilesScaledToDpi(true);

        // Si el conductor arrastra el mapa, deja de seguir al vehículo hasta tocar "centrar".
        map.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_MOVE) follow = false;
            return false;
        });

        line = new Polyline(map);
        Paint paint = line.getOutlinePaint();
        paint.setColor(ContextCompat.getColor(this, R.color.brand_500));
        paint.setStrokeWidth(ui.dp(this, 5));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setAntiAlias(true);
        line.setOnClickListener((polyline, mapView, eventPos) -> true);
        map.getOverlays().add(line);

        startMarker = marker(R.drawable.marker_start, "Inicio del recorrido");
        currentMarker = marker(R.drawable.marker_current, "Ubicación actual");
    }

    private Marker marker(int drawable, String title) {
        Marker m = new Marker(map);
        m.setIcon(ContextCompat.getDrawable(this, drawable));
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
        m.setTitle(title);
        m.setInfoWindow(null);
        m.setOnMarkerClickListener((mk, mv) -> true);
        m.setEnabled(false);
        map.getOverlays().add(m);
        return m;
    }

    private void drawPath() {
        List<double[]> points = store.getRouteId() == routeId ? store.getPoints() : new ArrayList<>();
        if (points.size() == drawnPoints) return;
        drawnPoints = points.size();

        // Trayecto y distancia recorrida (suma de los tramos entre puntos guardados).
        List<GeoPoint> geo = new ArrayList<>(points.size());
        double meters = 0;
        float[] step = new float[1];
        for (int i = 0; i < points.size(); i++) {
            double[] p = points.get(i);
            geo.add(new GeoPoint(p[0], p[1]));
            if (i > 0) {
                double[] prev = points.get(i - 1);
                Location.distanceBetween(prev[0], prev[1], p[0], p[1], step);
                meters += step[0];
            }
        }
        line.setPoints(geo);
        ((TextView) findViewById(R.id.tvDistance)).setText(meters < 1000
                ? String.format(Locale.US, "%.0f m", meters)
                : String.format(Locale.US, "%.2f km", meters / 1000));

        if (!geo.isEmpty()) {
            startMarker.setPosition(geo.get(0));
            startMarker.setEnabled(true);
        }
    }

    /** Posición del vehículo: la última del GPS, o el último punto guardado. */
    private GeoPoint vehiclePosition() {
        Location loc = store.getRouteId() == routeId ? store.getCurrent() : null;
        if (loc != null) return new GeoPoint(loc.getLatitude(), loc.getLongitude());
        double[] last = store.getRouteId() == routeId ? store.lastPoint() : null;
        return last != null ? new GeoPoint(last[0], last[1]) : null;
    }

    private void centerOnVehicle(boolean animate) {
        GeoPoint pos = vehiclePosition();
        if (pos == null) {
            if (animate) Toast.makeText(this, "Esperando la ubicación del GPS…", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!centeredOnce || map.getZoomLevelDouble() < 15) {
            map.getController().setZoom(17.0);
            map.getController().setCenter(pos);
            centeredOnce = true;
        } else if (animate) {
            map.getController().animateTo(pos);
        } else {
            map.getController().setCenter(pos);
        }
    }

    // ---------------------------------------------------------------- Estado en vivo

    @Override
    public void onTrackingChanged() {
        if (map == null) return;
        drawPath();

        GeoPoint pos = vehiclePosition();
        if (pos != null) {
            currentMarker.setPosition(pos);
            currentMarker.setEnabled(true);
            ((TextView) findViewById(R.id.tvCoords)).setText(
                    String.format(Locale.US, "%.5f, %.5f", pos.getLatitude(), pos.getLongitude()));
            if (follow) centerOnVehicle(true);
        }
        Location loc = store.getRouteId() == routeId ? store.getCurrent() : null;
        ((TextView) findViewById(R.id.tvAccuracy)).setText(loc != null && loc.hasAccuracy()
                ? String.format(Locale.US, "±%.0f m", loc.getAccuracy())
                : "—");
        map.invalidate();

        renderStatus();

        if (store.getRouteId() == routeId && store.getState() == TrackingStore.State.ENDED
                && store.getEndedMessage() != null) {
            showEnded(store.getEndedMessage());
        }
    }

    private void renderStatus() {
        boolean mine = store.getRouteId() == routeId;
        TrackingStore.State state = mine ? store.getState() : TrackingStore.State.WAITING_FIX;
        int pendingCount = mine ? store.getPending().size() : 0;
        int total = mine ? store.getPoints().size() : 0;

        String text;
        @ColorRes int bg, fg, dot;
        if (state == TrackingStore.State.GPS_OFF) {
            text = "Ubicación desactivada. Actívala para seguir registrando.";
            bg = R.color.red_50; fg = R.color.red_700; dot = R.color.red_600;
        } else if (mine && store.isOffline()) {
            text = "Sin conexión · " + pendingCount + (pendingCount == 1 ? " ubicación" : " ubicaciones") + " por enviar";
            bg = R.color.amber_50; fg = R.color.amber_700; dot = R.color.amber_500;
        } else if (state == TrackingStore.State.WAITING_FIX) {
            text = "Buscando señal GPS…";
            bg = R.color.stone_100; fg = R.color.stone_600; dot = R.color.stone_400;
        } else if (state == TrackingStore.State.WEAK_SIGNAL) {
            text = "Señal GPS débil · esperando una ubicación precisa";
            bg = R.color.amber_50; fg = R.color.amber_700; dot = R.color.amber_500;
        } else if (state == TrackingStore.State.STILL) {
            text = "Vehículo detenido · la ubicación no cambió";
            bg = R.color.amber_50; fg = R.color.amber_700; dot = R.color.amber_500;
        } else if (state == TrackingStore.State.ENDED) {
            text = "Registro detenido";
            bg = R.color.stone_100; fg = R.color.stone_600; dot = R.color.stone_400;
        } else {
            text = "Registrando ubicación cada 5 segundos…";
            bg = R.color.green_50; fg = R.color.green_700; dot = R.color.green_600;
        }

        TextView tv = findViewById(R.id.tvStatus);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, fg));
        findViewById(R.id.statusStrip).setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, bg)));
        findViewById(R.id.dotStatus).setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, dot)));
        ((TextView) findViewById(R.id.tvPoints)).setText(String.valueOf(total));

        // Chip de la tarjeta: "En ruta" o "Detenido".
        boolean stopped = state == TrackingStore.State.STILL;
        ((TextView) findViewById(R.id.tvChip)).setText(stopped ? "Detenido" : "En ruta");
        ((TextView) findViewById(R.id.tvChip)).setTextColor(ContextCompat.getColor(this, stopped ? R.color.amber_700 : R.color.brand_700));
        findViewById(R.id.chipStatus).setBackgroundTintList(ColorStateList.valueOf(
                ContextCompat.getColor(this, stopped ? R.color.amber_50 : R.color.brand_50)));
        findViewById(R.id.dotChip).setBackgroundTintList(ColorStateList.valueOf(
                ContextCompat.getColor(this, stopped ? R.color.amber_500 : R.color.green_600)));
    }

    private void renderElapsed() {
        if (baseElapsed < 0) return;
        long s = baseElapsed + (SystemClock.elapsedRealtime() - baseAt) / 1000;
        ((TextView) findViewById(R.id.tvElapsed)).setText(
                String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60));
    }

    // ---------------------------------------------------------------- Navegación

    private void openFinish() {
        Intent intent = new Intent(this, FinishRouteActivity.class);
        intent.putExtra(FinishRouteActivity.EXTRA_ROUTE_ID, routeId);
        startActivity(intent);
    }

    /** Volver no detiene el recorrido: el registro sigue en segundo plano. */
    private void goBack() {
        if (isTaskRoot()) {
            // Abierta desde la notificación: no hay pantalla detrás.
            startActivity(new Intent(this, MainActivity.class));
        }
        finish();
    }

    private void showEnded(String message) {
        if (endedDialog != null && endedDialog.isShowing()) return;
        endedDialog = dialogs.confirm(this, R.drawable.ic_alert, R.color.amber_500,
                "El recorrido terminó", message, "Aceptar", null, this::goHome);
    }

    private void goHome() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void sessionExpired() {
        TrackingService.stop(this);
        Toast.makeText(this, "Tu sesión expiró. Vuelve a ingresar.", Toast.LENGTH_LONG).show();
        session.clear();
        Intent intent = new Intent(this, loginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void applyInsets() {
        View header = findViewById(R.id.header);
        View bar = findViewById(R.id.bottomBar);
        View root = findViewById(R.id.root);
        ViewGroup.MarginLayoutParams headerLp = (ViewGroup.MarginLayoutParams) header.getLayoutParams();
        int headerTop = headerLp.topMargin;
        int barBottom = bar.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, 0);
            // La barra flotante baja bajo la barra de estado; el mapa sí llega hasta arriba.
            headerLp.topMargin = headerTop + bars.top;
            header.setLayoutParams(headerLp);
            bar.setPadding(bar.getPaddingLeft(), bar.getPaddingTop(),
                    bar.getPaddingRight(), barBottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
