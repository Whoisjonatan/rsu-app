package com.example.rsu_app;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.DrawableRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.pathPoint;
import com.example.rsu_app.model.trackingResponse;
import com.example.rsu_app.model.trackingRoute;
import com.example.rsu_app.util.sessionManager;
import com.example.rsu_app.util.ui;

import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.BoundingBox;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.CustomZoomButtonsController;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Detalle de un recorrido del historial: el trayecto completo en el mapa,
 * duración, distancia, ubicaciones, la observación que dejó el conductor y
 * los datos de la programación.
 */
public class RouteDetailActivity extends AppCompatActivity {

    public static final String EXTRA_ROUTE_ID = "route_id";

    /** Centro por defecto si el recorrido no tiene puntos (Chiclayo). */
    private static final GeoPoint DEFAULT_CENTER = new GeoPoint(-6.7714, -79.8409);

    private sessionManager session;
    private int routeId;
    private Call<trackingResponse> pending;
    private MapView map;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        session = new sessionManager(this);
        routeId = getIntent().getIntExtra(EXTRA_ROUTE_ID, 0);
        if (!session.isLoggedIn() || routeId == 0) {
            finish();
            return;
        }

        Configuration.getInstance().load(this, getSharedPreferences("osmdroid", MODE_PRIVATE));
        Configuration.getInstance().setUserAgentValue(getPackageName());

        setContentView(R.layout.activity_route_detail);
        applyInsets();
        setupMap();

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnLive).setOnClickListener(v -> {
            Intent intent = new Intent(this, TrackingActivity.class);
            intent.putExtra(TrackingActivity.EXTRA_ROUTE_ID, routeId);
            startActivity(intent);
        });

        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (map != null) map.onResume();
    }

    @Override
    protected void onPause() {
        if (map != null) map.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (pending != null) pending.cancel();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- Datos

    private void load() {
        pending = apiClient.getService().route("Bearer " + session.getToken(), routeId);
        pending.enqueue(new Callback<trackingResponse>() {
            @Override
            public void onResponse(Call<trackingResponse> call, Response<trackingResponse> response) {
                findViewById(R.id.progress).setVisibility(View.GONE);
                if (response.code() == 401 || response.code() == 403) {
                    Toast.makeText(RouteDetailActivity.this, "Tu sesión expiró. Vuelve a ingresar.", Toast.LENGTH_LONG).show();
                    session.clear();
                    Intent intent = new Intent(RouteDetailActivity.this, loginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                    return;
                }
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    Toast.makeText(RouteDetailActivity.this,
                            response.code() == 404 ? "Este recorrido ya no está disponible." : "No se pudo cargar el recorrido.",
                            Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                render(response.body().data);
            }

            @Override
            public void onFailure(Call<trackingResponse> call, Throwable t) {
                if (call.isCanceled()) return;
                Toast.makeText(RouteDetailActivity.this,
                        "No se pudo conectar con el servidor. Inténtalo de nuevo.", Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    // ---------------------------------------------------------------- Vistas

    private void render(trackingRoute r) {
        boolean live = "iniciado".equals(r.status);

        ((TextView) findViewById(R.id.tvCode)).setText(r.code != null ? "Recorrido " + r.code : "Detalle del recorrido");
        Date date = ui.parseDate(r.date);
        ((TextView) findViewById(R.id.tvDate)).setText(date != null ? ui.capitalize(ui.longDate(date)) : r.date);
        TextView status = findViewById(R.id.tvStatus);
        status.setText(live ? "En curso" : r.status_label);
        ui.styleBadge(this, status, live ? "live" : "blue");

        String start = ui.hourOf(r.started_at);
        String end = ui.hourOf(r.finished_at);
        ((TextView) findViewById(R.id.tvTimes)).setText(live
                ? "Iniciado a las " + (start != null ? start : "—") + " · en curso"
                : "De " + (start != null ? start : "—") + " a " + (end != null ? end : "—"));

        ((TextView) findViewById(R.id.tvDuration)).setText(ui.duration(r.elapsed_seconds));
        ((TextView) findViewById(R.id.tvDistance)).setText(ui.distance(r.distance_meters));
        int points = r.paths != null ? r.paths.size() : 0;
        ((TextView) findViewById(R.id.tvPoints)).setText(String.valueOf(points));

        TextView observation = findViewById(R.id.tvObservation);
        if (!ui.isBlank(r.observation)) {
            observation.setText(r.observation.trim());
            observation.setTextColor(ContextCompat.getColor(this, R.color.stone_800));
            observation.setTypeface(null, android.graphics.Typeface.NORMAL);
        } else {
            observation.setText(live ? "Se registra al finalizar el recorrido." : "No se registró ninguna observación.");
            observation.setTextColor(ContextCompat.getColor(this, R.color.stone_400));
            observation.setTypeface(null, android.graphics.Typeface.ITALIC);
        }

        renderDetails(r);
        drawPath(r.paths, live);

        findViewById(R.id.bottomBar).setVisibility(live ? View.VISIBLE : View.GONE);
        findViewById(R.id.content).setVisibility(View.VISIBLE);
    }

    private void renderDetails(trackingRoute r) {
        LinearLayout list = findViewById(R.id.detailList);
        list.removeAllViews();

        addDetail(list, R.drawable.ic_map_pin, "Zona", r.zone);
        if (!ui.isBlank(r.route)) addDetail(list, R.drawable.ic_route, "Ruta", r.route);

        String vehicle = null;
        if (r.vehicle != null) {
            vehicle = r.vehicle.plate;
            if (!ui.isBlank(r.vehicle.name)) vehicle += " · " + r.vehicle.name;
            if (!ui.isBlank(r.vehicle.code)) vehicle += " (" + r.vehicle.code + ")";
        }
        addDetail(list, R.drawable.ic_truck_small, "Vehículo", vehicle);

        String helpers = null;
        if (r.helpers != null && !r.helpers.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (String n : r.helpers) names.add(ui.prettyName(n));
            helpers = TextUtils.join("\n", names);
        }
        addDetail(list, R.drawable.ic_users, "Ayudantes", helpers);

        addDetail(list, R.drawable.ic_clock, "Turno", r.schedule != null
                ? r.schedule.name + " (" + r.schedule.time_start + " – " + r.schedule.time_end + ")"
                : null);
        addDetail(list, R.drawable.ic_play, "Inicio", dateTime(r.started_at));
        addDetail(list, R.drawable.ic_flag, "Fin", "iniciado".equals(r.status) ? "En curso" : dateTime(r.finished_at));
        addDetail(list, R.drawable.ic_calendar, "Programación", r.code);
    }

    private void addDetail(LinearLayout parent, @DrawableRes int icon, String label, String value) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_detail_row, parent, false);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.label)).setText(label);
        TextView tv = row.findViewById(R.id.value);
        if (ui.isBlank(value)) {
            tv.setText("No asignado");
            tv.setTextColor(ContextCompat.getColor(this, R.color.stone_400));
        } else {
            tv.setText(value);
        }
        parent.addView(row);
    }

    /** "2026-11-16 16:50:12" → "16/11/2026 · 16:50". */
    private static String dateTime(String value) {
        if (value == null || value.length() < 16) return null;
        return value.substring(8, 10) + "/" + value.substring(5, 7) + "/" + value.substring(0, 4)
                + " · " + value.substring(11, 16);
    }

    // ---------------------------------------------------------------- Mapa

    @SuppressLint("ClickableViewAccessibility")
    private void setupMap() {
        map = findViewById(R.id.map);
        map.setTileSource(TileSourceFactory.MAPNIK);
        map.setMultiTouchControls(true);
        map.setTilesScaledToDpi(true);
        map.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.NEVER);
        map.setMinZoomLevel(5.0);
        map.setMaxZoomLevel(19.0);
        map.getController().setZoom(14.0);
        map.getController().setCenter(DEFAULT_CENTER);

        // Dentro del ScrollView: mientras se toca el mapa, el scroll de la pantalla no le roba el gesto.
        map.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            v.getParent().requestDisallowInterceptTouchEvent(
                    action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL);
            return false;
        });
    }

    private void drawPath(List<pathPoint> paths, boolean live) {
        if (paths == null || paths.isEmpty()) {
            findViewById(R.id.tvNoPath).setVisibility(View.VISIBLE);
            return;
        }

        List<GeoPoint> geo = new ArrayList<>(paths.size());
        for (pathPoint p : paths) geo.add(new GeoPoint(p.latitude, p.longitude));

        Polyline line = new Polyline(map);
        Paint paint = line.getOutlinePaint();
        paint.setColor(ContextCompat.getColor(this, R.color.brand_500));
        paint.setStrokeWidth(ui.dp(this, 5));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setAntiAlias(true);
        line.setPoints(geo);
        line.setOnClickListener((polyline, mapView, eventPos) -> true);
        map.getOverlays().add(line);

        map.getOverlays().add(marker(geo.get(0), R.drawable.marker_start));
        map.getOverlays().add(marker(geo.get(geo.size() - 1), live ? R.drawable.marker_current : R.drawable.marker_end));

        if (geo.size() == 1) {
            map.getController().setZoom(17.0);
            map.getController().setCenter(geo.get(0));
        } else {
            BoundingBox box = BoundingBox.fromGeoPointsSafe(geo);
            // Encuadra cuando el mapa ya tiene tamaño (antes del primer layout mide 0).
            map.post(() -> map.zoomToBoundingBox(box.increaseByScale(1.3f), false, ui.dp(this, 24)));
        }
        map.invalidate();
    }

    private Marker marker(GeoPoint point, @DrawableRes int icon) {
        Marker m = new Marker(map);
        m.setPosition(point);
        m.setIcon(ContextCompat.getDrawable(this, icon));
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
        m.setInfoWindow(null);
        m.setOnMarkerClickListener((mk, mv) -> true);
        return m;
    }

    private void applyInsets() {
        View header = findViewById(R.id.header);
        View bar = findViewById(R.id.bottomBar);
        View scroll = findViewById(R.id.scroll);
        View root = findViewById(R.id.root);
        int headerTop = header.getPaddingTop();
        int barBottom = bar.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, 0);
            header.setPadding(header.getPaddingLeft(), headerTop + bars.top,
                    header.getPaddingRight(), header.getPaddingBottom());
            bar.setPadding(bar.getPaddingLeft(), bar.getPaddingTop(),
                    bar.getPaddingRight(), barBottom + bars.bottom);
            // Sin barra inferior, el final del contenido no queda bajo la navegación.
            scroll.setPadding(0, 0, 0, bar.getVisibility() == View.VISIBLE ? 0 : bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
