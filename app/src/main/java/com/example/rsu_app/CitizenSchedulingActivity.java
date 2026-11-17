package com.example.rsu_app;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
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
import com.example.rsu_app.model.citizenScheduling;
import com.example.rsu_app.model.citizenSchedulingResponse;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.auth;
import com.example.rsu_app.util.maps;
import com.example.rsu_app.util.ui;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;

import java.util.Date;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Ciudadano › Detalle de una programación de su zona: turno, vehículo, zona
 * en el mapa y el botón para seguir el recorrido (en vivo o ya realizado).
 */
public class CitizenSchedulingActivity extends AppCompatActivity {

    public static final String EXTRA_ID = "scheduling_id";

    private int schedulingId;
    private Call<citizenSchedulingResponse> pending;
    private MapView map;
    private boolean mapDrawn;
    private citizenScheduling current;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        schedulingId = getIntent().getIntExtra(EXTRA_ID, 0);
        if (schedulingId == 0) {
            finish();
            return;
        }

        maps.init(this);
        setContentView(R.layout.activity_citizen_scheduling);
        applyInsets();
        map = findViewById(R.id.map);
        maps.setup(map, true);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnRefresh).setOnClickListener(v -> load());
        findViewById(R.id.btnRoute).setOnClickListener(v -> openRoute());

        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        map.onResume();
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        load(); // Pudo haber iniciado, terminado o haberse calificado.
    }

    @Override
    protected void onPause() {
        map.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (pending != null) pending.cancel();
        super.onDestroy();
    }

    private void load() {
        if (pending != null) pending.cancel();
        pending = apiClient.getService().citizenScheduling(auth.bearer(this), schedulingId);
        pending.enqueue(new Callback<citizenSchedulingResponse>() {
            @Override
            public void onResponse(Call<citizenSchedulingResponse> call, Response<citizenSchedulingResponse> response) {
                findViewById(R.id.progress).setVisibility(View.GONE);
                if (response.code() == 401 || response.code() == 403) {
                    auth.expired(CitizenSchedulingActivity.this);
                    return;
                }
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    Toast.makeText(CitizenSchedulingActivity.this, response.code() == 404
                            ? "Esta programación ya no está disponible."
                            : apiErrors.message(response, "No se pudo cargar la programación."), Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                render(response.body().data);
            }

            @Override
            public void onFailure(Call<citizenSchedulingResponse> call, Throwable t) {
                if (call.isCanceled()) return;
                findViewById(R.id.progress).setVisibility(View.GONE);
                Toast.makeText(CitizenSchedulingActivity.this, "No se pudo conectar con el servidor.", Toast.LENGTH_LONG).show();
                if (current == null) finish();
            }
        });
    }

    private void render(citizenScheduling s) {
        current = s;
        ((TextView) findViewById(R.id.tvCode)).setText(s.code != null ? "Programación " + s.code : "Programación");
        Date date = ui.parseDate(s.date);
        ((TextView) findViewById(R.id.tvDayLabel)).setText(s.is_today ? "Hoy" : "Próxima recolección");
        ((TextView) findViewById(R.id.tvDate)).setText(date != null ? ui.capitalize(ui.longDate(date)) : s.date);
        TextView status = findViewById(R.id.tvStatus);
        status.setText(s.route_status_label);
        ui.styleBadge(this, status, s.route_status_tone);
        ((TextView) findViewById(R.id.tvShift)).setText(s.schedule != null
                ? "Turno " + s.schedule.name + " · " + s.schedule.time_start + " – " + s.schedule.time_end
                : "Sin turno");

        String zone = new com.example.rsu_app.util.sessionManager(this).getZoneName();
        ((TextView) findViewById(R.id.tvZoneTitle)).setText("Zona " + (ui.isBlank(zone) ? "" : zone)
                + (ui.isBlank(s.district) ? "" : " · " + s.district));

        LinearLayout list = findViewById(R.id.detailList);
        list.removeAllViews();
        addDetail(list, R.drawable.ic_calendar, "Fecha", date != null ? ui.capitalize(ui.longDate(date)) : s.date);
        addDetail(list, R.drawable.ic_clock, "Horario del turno", s.schedule != null
                ? s.schedule.name + " (" + s.schedule.time_start + " – " + s.schedule.time_end + ")" : null);
        String vehicle = null;
        if (s.vehicle != null) {
            vehicle = s.vehicle.plate;
            if (!ui.isBlank(s.vehicle.name)) vehicle += " · " + s.vehicle.name;
        }
        addDetail(list, R.drawable.ic_truck_small, "Vehículo", vehicle);
        if (!ui.isBlank(s.route_name)) addDetail(list, R.drawable.ic_route, "Ruta", s.route_name);
        addDetail(list, R.drawable.ic_play, "Inicio del recorrido", s.started_at != null ? s.started_at : "Aún no inicia");
        if (s.finished_at != null) addDetail(list, R.drawable.ic_flag, "Fin del recorrido", s.finished_at);

        if (s.my_rating != null) {
            ((TextView) findViewById(R.id.tvMyStars)).setText(ui.stars(s.my_rating.stars));
            TextView comment = findViewById(R.id.tvMyComment);
            comment.setText(ui.isBlank(s.my_rating.comment) ? "Sin comentario" : "“" + s.my_rating.comment + "”");
            findViewById(R.id.ratingCard).setVisibility(View.VISIBLE);
        } else {
            findViewById(R.id.ratingCard).setVisibility(View.GONE);
        }

        drawZone(s.zone_perimeter);
        renderAction(s);
        findViewById(R.id.content).setVisibility(View.VISIBLE);
    }

    private void renderAction(citizenScheduling s) {
        TextView hint = findViewById(R.id.tvRouteHint);
        com.google.android.material.button.MaterialButton btn = findViewById(R.id.btnRoute);
        boolean live = "iniciado".equals(s.route_status);
        boolean done = "finalizado".equals(s.route_status);
        boolean available = s.vehicleroute_id != null && (live || done);

        btn.setEnabled(available);
        if (live) {
            btn.setText("Ver recorrido en mapa");
            hint.setText("El camión está recorriendo tu zona ahora mismo.");
            hint.setTextColor(ContextCompat.getColor(this, R.color.green_700));
        } else if (done) {
            btn.setText(s.my_rating == null ? "Ver recorrido y calificar" : "Ver recorrido en mapa");
            hint.setText("El recorrido ya terminó. Puedes ver el trayecto" + (s.my_rating == null ? " y calificar el servicio." : "."));
            hint.setTextColor(ContextCompat.getColor(this, R.color.stone_600));
        } else {
            btn.setText("Ver recorrido en mapa");
            hint.setText("bloqueado".equals(s.route_status)
                    ? "El recorrido de hoy fue suspendido."
                    : "El recorrido aún no inicia. Podrás seguirlo en vivo cuando salga el camión.");
            hint.setTextColor(ContextCompat.getColor(this, R.color.stone_500));
        }
        findViewById(R.id.bottomBar).setVisibility(View.VISIBLE);
    }

    private void openRoute() {
        if (current == null || current.vehicleroute_id == null) return;
        Intent intent = new Intent(this, CitizenRouteActivity.class);
        intent.putExtra(CitizenRouteActivity.EXTRA_ROUTE_ID, (int) current.vehicleroute_id);
        startActivity(intent);
    }

    private void drawZone(double[][] perimeter) {
        if (mapDrawn) return;
        List<GeoPoint> points = maps.points(perimeter);
        if (points.size() < 3) {
            findViewById(R.id.tvNoMap).setVisibility(View.VISIBLE);
            return;
        }
        mapDrawn = true;
        map.getOverlays().add(maps.zone(this, map, perimeter, true));
        maps.fit(this, map, points);
        map.invalidate();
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

    private void applyInsets() {
        View header = findViewById(R.id.header);
        View bar = findViewById(R.id.bottomBar);
        View root = findViewById(R.id.root);
        int headerTop = header.getPaddingTop();
        int barBottom = bar.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, 0);
            header.setPadding(header.getPaddingLeft(), headerTop + bars.top, header.getPaddingRight(), header.getPaddingBottom());
            bar.setPadding(bar.getPaddingLeft(), bar.getPaddingTop(), bar.getPaddingRight(), barBottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
