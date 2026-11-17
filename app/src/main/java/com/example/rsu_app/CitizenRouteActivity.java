package com.example.rsu_app;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.ColorRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.citizen.RatingDialog;
import com.example.rsu_app.model.citizenRoute;
import com.example.rsu_app.model.citizenRouteResponse;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.auth;
import com.example.rsu_app.util.dialogs;
import com.example.rsu_app.util.maps;
import com.example.rsu_app.util.ui;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Ciudadano › Recorrido en el mapa. Mientras está en curso consulta cada 5
 * segundos los puntos nuevos que manda la app del conductor y mueve el camión;
 * cuando termina muestra el trayecto completo y la calificación del servicio.
 */
public class CitizenRouteActivity extends AppCompatActivity {

    public static final String EXTRA_ROUTE_ID = "route_id";
    private static final long POLL_MS = 5000;
    /** Sin un punto nuevo en este tiempo se avisa "sin señal". */
    private static final int SIGNAL_TIMEOUT_S = 30;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int routeId;
    private int lastPointId;
    private Call<citizenRouteResponse> pending;
    private citizenRoute current;
    private String previousStatus;

    private MapView map;
    private Polyline line;
    private Marker startMarker, truckMarker;
    private final List<GeoPoint> path = new ArrayList<>();
    private boolean follow = true;
    private boolean fitted;

    // Cronómetro: los segundos que dio el servidor + lo que pasó desde esa respuesta.
    private long baseAt;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            load();
        }
    };

    private final Runnable clock = new Runnable() {
        @Override
        public void run() {
            renderClock();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        routeId = getIntent().getIntExtra(EXTRA_ROUTE_ID, 0);
        if (routeId == 0) {
            finish();
            return;
        }

        maps.init(this);
        setContentView(R.layout.activity_citizen_route);
        applyInsets();
        setupMap();

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnLocate).setOnClickListener(v -> {
            follow = true;
            centerOnTruck(true);
        });
        findViewById(R.id.btnRate).setOnClickListener(v -> rate());

        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        map.onResume();
        handler.post(clock);
        if (current != null && "iniciado".equals(current.status)) {
            handler.removeCallbacks(poll);
            handler.post(poll);
        }
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(poll);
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
        pending = apiClient.getService().citizenRoute(auth.bearer(this), routeId, lastPointId);
        pending.enqueue(new Callback<citizenRouteResponse>() {
            @Override
            public void onResponse(Call<citizenRouteResponse> call, Response<citizenRouteResponse> response) {
                findViewById(R.id.progress).setVisibility(View.GONE);
                if (response.code() == 401 || response.code() == 403) {
                    auth.expired(CitizenRouteActivity.this);
                    return;
                }
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    if (current == null) {
                        Toast.makeText(CitizenRouteActivity.this, response.code() == 404
                                ? "Este recorrido no está disponible."
                                : apiErrors.message(response, "No se pudo cargar el recorrido."), Toast.LENGTH_LONG).show();
                        finish();
                        return;
                    }
                    schedulePoll();
                    return;
                }
                apply(response.body());
            }

            @Override
            public void onFailure(Call<citizenRouteResponse> call, Throwable t) {
                if (call.isCanceled()) return;
                findViewById(R.id.progress).setVisibility(View.GONE);
                if (current == null) {
                    Toast.makeText(CitizenRouteActivity.this, "No se pudo conectar con el servidor.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                status("Sin conexión · reintentando…", R.color.amber_50, R.color.amber_700, R.color.amber_500);
                schedulePoll();
            }
        });
    }

    private void apply(citizenRouteResponse body) {
        citizenRoute r = body.data;
        boolean first = current == null;
        // La zona solo viene en la primera consulta.
        if (r.zone_perimeter == null && current != null) r.zone_perimeter = current.zone_perimeter;
        current = r;
        baseAt = SystemClock.elapsedRealtime();

        if (first && r.zone_perimeter != null && r.zone_perimeter.length >= 3) {
            map.getOverlays().add(0, maps.zone(this, map, r.zone_perimeter, true));
        }
        if (body.points != null) {
            for (citizenRouteResponse.Point p : body.points) {
                path.add(new GeoPoint(p.latitude, p.longitude));
                lastPointId = Math.max(lastPointId, p.id);
            }
            line.setPoints(path);
        }

        render(r);
        drawMarkers(r);

        if (!fitted) {
            List<GeoPoint> focus = new ArrayList<>(path);
            if (focus.isEmpty()) focus.addAll(maps.points(r.zone_perimeter));
            maps.fit(this, map, focus);
            fitted = true;
        } else if (follow && "iniciado".equals(r.status)) {
            centerOnTruck(true);
        }
        map.invalidate();

        // El recorrido terminó mientras el ciudadano lo miraba: se le invita a calificar.
        if ("iniciado".equals(previousStatus) && "finalizado".equals(r.status) && r.my_rating == null) {
            dialogs.confirm(this, R.drawable.ic_check, R.color.green_600, "El recorrido terminó",
                    "El camión ya pasó por tu zona. ¿Cómo fue el servicio?", "Calificar", "Después", this::rate);
        }
        previousStatus = r.status;
        schedulePoll();
    }

    private void schedulePoll() {
        handler.removeCallbacks(poll);
        if (current != null && "iniciado".equals(current.status)) handler.postDelayed(poll, POLL_MS);
    }

    // ---------------------------------------------------------------- Vistas

    private void render(citizenRoute r) {
        boolean live = "iniciado".equals(r.status);
        ((TextView) findViewById(R.id.tvTitle)).setText(live ? "Recorrido en vivo" : "Recorrido realizado");
        Date date = ui.parseDate(r.date);
        String day = date != null ? ui.capitalize(new java.text.SimpleDateFormat("EEE d 'de' MMM", ui.PERU).format(date)) : r.date;
        ((TextView) findViewById(R.id.tvSubtitle)).setText((r.code != null ? r.code + " · " : "") + day);

        TextView chip = findViewById(R.id.tvChip);
        chip.setText(live ? "● En vivo" : r.status_label);
        ui.styleBadge(this, chip, live ? "live" : "blue");

        if (live) {
            boolean lost = r.seconds_since_last == null || r.seconds_since_last > SIGNAL_TIMEOUT_S;
            if (r.seconds_since_last == null) {
                status("El camión inició el recorrido · esperando su primera ubicación", R.color.stone_100, R.color.stone_600, R.color.stone_400);
            } else if (lost) {
                status("Sin señal del camión desde las " + (r.last != null ? r.last.at.substring(0, 5) : "—"), R.color.amber_50, R.color.amber_700, R.color.amber_500);
            } else {
                status("En vivo · se actualiza cada 5 segundos", R.color.green_50, R.color.green_700, R.color.green_600);
            }
        } else {
            String end = ui.hourOf(r.finished_at);
            status("Recorrido finalizado" + (end != null ? " a las " + end : ""), R.color.blue_50, R.color.blue_700, R.color.blue_700);
        }

        renderClock();
        ((TextView) findViewById(R.id.tvDistance)).setText(ui.distance(r.distance_meters));
        ((TextView) findViewById(R.id.tvRatingAvg)).setText(r.rating_average != null
                ? String.format(Locale.US, "★ %.1f", r.rating_average) : "—");
        ((TextView) findViewById(R.id.tvRatingCount)).setText(r.rating_count == 0 ? "Sin calificar"
                : r.rating_count + (r.rating_count == 1 ? " opinión" : " opiniones"));

        List<String> info = new ArrayList<>();
        if (r.vehicle != null) {
            info.add(r.vehicle.plate);
            if (!ui.isBlank(r.vehicle.name)) info.add(r.vehicle.name);
        }
        if (r.schedule != null) info.add("Turno " + r.schedule.name);
        ((TextView) findViewById(R.id.tvVehicle)).setText(android.text.TextUtils.join(" · ", info));

        // Calificación
        View box = findViewById(R.id.ratingBox);
        box.setVisibility(r.can_rate ? View.VISIBLE : View.GONE);
        if (r.can_rate) {
            View mine = findViewById(R.id.myRating);
            if (r.my_rating != null) {
                ((TextView) findViewById(R.id.tvMyStars)).setText(ui.stars(r.my_rating.stars));
                ((TextView) findViewById(R.id.tvMyComment)).setText(ui.isBlank(r.my_rating.comment)
                        ? "Sin comentario" : "“" + r.my_rating.comment + "”");
                mine.setVisibility(View.VISIBLE);
                ((TextView) findViewById(R.id.btnRate)).setText("Editar mi calificación");
            } else {
                mine.setVisibility(View.GONE);
                ((TextView) findViewById(R.id.btnRate)).setText("Calificar el servicio");
            }
        }
        findViewById(R.id.btnLocate).setVisibility(live ? View.VISIBLE : View.GONE);
    }

    private void renderClock() {
        if (current == null) return;
        long s = current.elapsed_seconds;
        if ("iniciado".equals(current.status)) s += (SystemClock.elapsedRealtime() - baseAt) / 1000;
        ((TextView) findViewById(R.id.tvElapsed)).setText("iniciado".equals(current.status)
                ? String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
                : ui.duration(s));
    }

    private void status(String text, @ColorRes int bg, @ColorRes int fg, @ColorRes int dot) {
        TextView tv = findViewById(R.id.tvStatus);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, fg));
        findViewById(R.id.statusStrip).setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, bg)));
        findViewById(R.id.dotStatus).setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, dot)));
    }

    private void rate() {
        if (current == null || !current.can_rate) return;
        RatingDialog.show(this, routeId, current.my_rating, saved -> {
            saved.zone_perimeter = current.zone_perimeter;
            saved.last = current.last;
            saved.seconds_since_last = current.seconds_since_last;
            current = saved;
            render(saved);
        });
    }

    // ---------------------------------------------------------------- Mapa

    private void setupMap() {
        map = findViewById(R.id.map);
        maps.setup(map, false);
        map.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_MOVE) follow = false;
            return false;
        });
        line = maps.path(this, map);
        map.getOverlays().add(line);
        startMarker = maps.marker(this, map, R.drawable.marker_start);
        startMarker.setEnabled(false);
        map.getOverlays().add(startMarker);
        truckMarker = maps.marker(this, map, R.drawable.marker_truck);
        truckMarker.setEnabled(false);
        map.getOverlays().add(truckMarker);
    }

    private void drawMarkers(citizenRoute r) {
        if (!path.isEmpty()) {
            startMarker.setPosition(path.get(0));
            startMarker.setEnabled(true);
        }
        GeoPoint truck = r.last != null ? new GeoPoint(r.last.lat, r.last.lng) : (path.isEmpty() ? null : path.get(path.size() - 1));
        if (truck != null) {
            truckMarker.setPosition(truck);
            // Ya finalizado, el punto final se marca en rojo en vez del camión.
            truckMarker.setIcon(ContextCompat.getDrawable(this, "iniciado".equals(r.status) ? R.drawable.marker_truck : R.drawable.marker_end));
            truckMarker.setEnabled(true);
        }
    }

    private void centerOnTruck(boolean animate) {
        if (!truckMarker.isEnabled()) return;
        if (map.getZoomLevelDouble() < 15) map.getController().setZoom(16.5);
        if (animate) map.getController().animateTo(truckMarker.getPosition());
        else map.getController().setCenter(truckMarker.getPosition());
    }

    private void applyInsets() {
        View header = findViewById(R.id.header);
        View bar = findViewById(R.id.bottomBar);
        View root = findViewById(R.id.root);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) header.getLayoutParams();
        int top = lp.topMargin;
        int barBottom = bar.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, 0);
            lp.topMargin = top + bars.top;
            header.setLayoutParams(lp);
            bar.setPadding(bar.getPaddingLeft(), bar.getPaddingTop(), bar.getPaddingRight(), barBottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
