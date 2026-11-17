package com.example.rsu_app;

import android.Manifest;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.DrawableRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.schedulingDetail;
import com.example.rsu_app.model.schedulingDetailResponse;
import com.example.rsu_app.model.trackingResponse;
import com.example.rsu_app.model.trackingRoute;
import com.example.rsu_app.tracking.TrackingService;
import com.example.rsu_app.tracking.TrackingStore;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.dialogs;
import com.example.rsu_app.util.sessionManager;
import com.example.rsu_app.util.ui;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Detalle de una programación del conductor: datos del recorrido, asistencia
 * del personal en el turno y el botón para iniciar el recorrido, que solo se
 * habilita cuando todos marcaron asistencia. Al iniciarlo se abre el
 * seguimiento en vivo ({@link TrackingActivity}).
 */
public class SchedulingDetailActivity extends AppCompatActivity {

    public static final String EXTRA_ID = "scheduling_id";

    private sessionManager session;
    private int schedulingId;
    private Call<schedulingDetailResponse> pending;

    private View progress, errorCard, content, bottomBar;
    private MaterialButton btnStart;
    private schedulingDetail current;

    private final ActivityResultLauncher<String[]> permissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), this::onPermissionResult);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        session = new sessionManager(this);
        schedulingId = getIntent().getIntExtra(EXTRA_ID, 0);
        if (!session.isLoggedIn() || schedulingId == 0) {
            finish();
            return;
        }

        setContentView(R.layout.activity_scheduling_detail);
        applyInsets();

        progress = findViewById(R.id.progress);
        errorCard = findViewById(R.id.errorCard);
        content = findViewById(R.id.content);
        bottomBar = findViewById(R.id.bottomBar);
        btnStart = findViewById(R.id.btnStart);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnRefresh).setOnClickListener(v -> load());
        findViewById(R.id.btnRetry).setOnClickListener(v -> load());
        btnStart.setOnClickListener(v -> confirmStart());

        load();
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        // Al volver, alguien pudo haber marcado asistencia.
        load();
    }

    @Override
    protected void onDestroy() {
        if (pending != null) pending.cancel();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- Datos

    private void load() {
        if (pending != null) pending.cancel();
        errorCard.setVisibility(View.GONE);
        if (content.getVisibility() != View.VISIBLE) progress.setVisibility(View.VISIBLE);

        pending = apiClient.getService().schedulingDetail("Bearer " + session.getToken(), schedulingId);
        pending.enqueue(new Callback<schedulingDetailResponse>() {
            @Override
            public void onResponse(Call<schedulingDetailResponse> call, Response<schedulingDetailResponse> response) {
                progress.setVisibility(View.GONE);
                if (response.code() == 401 || response.code() == 403) {
                    Toast.makeText(SchedulingDetailActivity.this, "Tu sesión expiró. Vuelve a ingresar.", Toast.LENGTH_LONG).show();
                    session.clear();
                    Intent intent = new Intent(SchedulingDetailActivity.this, loginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                    return;
                }
                if (response.code() == 404) {
                    Toast.makeText(SchedulingDetailActivity.this, "Esta programación ya no está disponible.", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    showError("El servidor respondió con un error (" + response.code() + ").");
                    return;
                }
                render(response.body().data);
            }

            @Override
            public void onFailure(Call<schedulingDetailResponse> call, Throwable t) {
                if (call.isCanceled()) return;
                progress.setVisibility(View.GONE);
                showError("No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.");
            }
        });
    }

    private void showError(String message) {
        if (content.getVisibility() == View.VISIBLE) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            return;
        }
        ((TextView) findViewById(R.id.tvError)).setText(message);
        errorCard.setVisibility(View.VISIBLE);
    }

    // ---------------------------------------------------------------- Vistas

    private void render(schedulingDetail s) {
        // Cabecera
        ((TextView) findViewById(R.id.tvCode)).setText(
                s.code != null ? "Programación " + s.code : "Programación");
        Date date = ui.parseDate(s.date);
        ((TextView) findViewById(R.id.tvDayLabel)).setText(s.is_today ? "Hoy" : "Próximo recorrido");
        ((TextView) findViewById(R.id.tvDate)).setText(date != null ? ui.capitalize(ui.longDate(date)) : "—");
        String shift = s.schedule != null
                ? "Turno " + s.schedule.name + " · " + s.schedule.time_start + " – " + s.schedule.time_end
                : "Sin turno";
        ((TextView) findViewById(R.id.tvShift)).setText(shift);
        TextView status = findViewById(R.id.tvStatus);
        status.setText(s.route_status_label);
        ui.styleBadge(this, status, s.route_status_tone);

        renderCrew(s);
        renderDetails(s);

        // Iniciar recorrido: solo habilitado si el servidor dice que se puede.
        current = s;
        TextView hint = findViewById(R.id.tvStartHint);
        if (inProgress()) {
            btnStart.setEnabled(true);
            btnStart.setText("Ver recorrido en curso");
            btnStart.setIconResource(R.drawable.ic_route);
            hint.setText("El recorrido está en curso y se está registrando la ubicación.");
            hint.setTextColor(ContextCompat.getColor(this, R.color.brand_600));
            content.setVisibility(View.VISIBLE);
            bottomBar.setVisibility(View.VISIBLE);
            return;
        }
        btnStart.setText("Iniciar recorrido");
        btnStart.setIconResource(R.drawable.ic_play);
        btnStart.setEnabled(s.can_start && s.vehicleroute_id > 0);
        if (s.can_start) {
            hint.setText("Todo el personal marcó asistencia.");
            hint.setTextColor(ContextCompat.getColor(this, R.color.brand_600));
        } else {
            hint.setText(s.start_blocker != null ? s.start_blocker : "Aún no se puede iniciar el recorrido.");
            hint.setTextColor(ContextCompat.getColor(this, R.color.stone_500));
        }

        content.setVisibility(View.VISIBLE);
        bottomBar.setVisibility(View.VISIBLE);
    }

    private void renderCrew(schedulingDetail s) {
        LinearLayout list = findViewById(R.id.crewList);
        list.removeAllViews();

        int total = s.crew != null ? s.crew.size() : 0;
        int attended = 0;

        if (total == 0) {
            TextView empty = new TextView(this);
            empty.setText("Esta programación no tiene personal asignado.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.stone_500));
            empty.setPadding(0, ui.dp(this, 8), 0, ui.dp(this, 12));
            list.addView(empty);
        } else {
            for (schedulingDetail.CrewMember m : s.crew) {
                if (m.attended) attended++;
                list.addView(crewRow(m, list));
            }
        }

        TextView count = findViewById(R.id.tvAttendanceCount);
        count.setText(attended + " de " + total);
        ui.styleBadge(this, count, total > 0 && attended == total ? "green" : (attended > 0 ? "amber" : "slate"));

        ((TextView) findViewById(R.id.tvAttendanceHint)).setText(s.is_today
                ? "Marcación de entrada en el turno de hoy"
                : "La asistencia se marca el mismo día del recorrido");
    }

    private View crewRow(schedulingDetail.CrewMember m, LinearLayout parent) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_crew_member, parent, false);
        String name = ui.prettyName(m.full_name);

        // Avatar con iniciales; el propio conductor en verde institucional.
        TextView avatar = row.findViewById(R.id.tvAvatar);
        avatar.setText(ui.initials(name));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(ContextCompat.getColor(this, m.is_me ? R.color.brand_600 : R.color.brand_50));
        avatar.setBackground(circle);
        avatar.setTextColor(ContextCompat.getColor(this, m.is_me ? R.color.cream_50 : R.color.brand_700));

        ((TextView) row.findViewById(R.id.tvRole)).setText(m.is_me ? m.role + " (Yo)" : m.role);
        ((TextView) row.findViewById(R.id.tvName)).setText(name);

        if (!ui.isBlank(m.check_in)) {
            TextView checkIn = row.findViewById(R.id.tvCheckIn);
            checkIn.setText("Entrada " + m.check_in);
            checkIn.setVisibility(View.VISIBLE);
        }

        TextView badge = row.findViewById(R.id.tvAttendance);
        badge.setText(m.attendance_label);
        ui.styleBadge(this, badge, m.attendance_tone);
        return row;
    }

    private void renderDetails(schedulingDetail s) {
        LinearLayout list = findViewById(R.id.detailList);
        list.removeAllViews();

        addDetail(list, R.drawable.ic_map_pin, "Zona", s.zone);
        // La ruta es opcional en la programación: sin ruta, la fila no se muestra.
        if (!ui.isBlank(s.route)) addDetail(list, R.drawable.ic_route, "Ruta", s.route);

        String vehicle = null;
        if (s.vehicle != null) {
            vehicle = s.vehicle.plate;
            if (!ui.isBlank(s.vehicle.name)) vehicle += " · " + s.vehicle.name;
            if (!ui.isBlank(s.vehicle.code)) vehicle += " (" + s.vehicle.code + ")";
        }
        addDetail(list, R.drawable.ic_truck_small, "Vehículo", vehicle);

        String programming = s.code;
        if (s.status_label != null) programming = (programming != null ? programming + " · " : "") + s.status_label;
        addDetail(list, R.drawable.ic_calendar, "Programación", programming);

        if (!ui.isBlank(s.notes)) addDetail(list, R.drawable.ic_alert, "Notas", s.notes.trim());

        View blockBox = findViewById(R.id.blockBox);
        if (!ui.isBlank(s.block_reason)) {
            ((TextView) findViewById(R.id.tvBlock)).setText(s.block_reason);
            blockBox.setVisibility(View.VISIBLE);
        } else {
            blockBox.setVisibility(View.GONE);
        }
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

    // ---------------------------------------------------------------- Iniciar

    private boolean inProgress() {
        return current != null && current.vehicleroute_id > 0 && "iniciado".equals(current.route_status);
    }

    /**
     * Con el recorrido ya en curso el botón solo abre el seguimiento. Si no,
     * confirma el inicio: todo el personal asistió y desde ahí se registra la
     * ubicación cada 5 segundos.
     */
    private void confirmStart() {
        if (current == null) return;
        if (inProgress()) {
            openTracking(current.vehicleroute_id);
            return;
        }
        if (!current.can_start || current.vehicleroute_id == 0) return;

        dialogs.confirm(this, R.drawable.ic_check, R.color.green_600,
                "Todo el personal ha asistido",
                "Al iniciar se registrará la hora de inicio y la ubicación del vehículo cada 5 segundos, hasta que finalices el recorrido.",
                "Iniciar recorrido", "Cancelar", this::checkLocationAndStart);
    }

    /** Sin permiso o con la ubicación apagada no se inicia: el recorrido quedaría sin trayecto. */
    private void checkLocationAndStart() {
        if (!TrackingService.hasPermission(this)) {
            List<String> perms = new ArrayList<>();
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS);
            }
            permissionLauncher.launch(perms.toArray(new String[0]));
            return;
        }
        if (!TrackingService.isLocationEnabled(this)) {
            dialogs.confirm(this, R.drawable.ic_map_pin, R.color.amber_500,
                    "Activa la ubicación",
                    "La ubicación del teléfono está desactivada. Actívala para registrar el recorrido.",
                    "Activar ubicación", "Cancelar",
                    () -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
            return;
        }
        startRoute();
    }

    private void onPermissionResult(Map<String, Boolean> result) {
        if (TrackingService.hasPermission(this)) {
            checkLocationAndStart();
            return;
        }
        dialogs.confirm(this, R.drawable.ic_map_pin, R.color.red_600,
                "Se necesita tu ubicación",
                "Sin permiso de ubicación no se puede registrar el recorrido. Actívalo en los ajustes de la aplicación.",
                "Abrir ajustes", "Ahora no",
                () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null))));
    }

    private void startRoute() {
        final int routeId = current.vehicleroute_id;
        btnStart.setEnabled(false);
        btnStart.setText("Iniciando…");

        apiClient.getService().startRoute("Bearer " + session.getToken(), routeId)
                .enqueue(new Callback<trackingResponse>() {
                    @Override
                    public void onResponse(Call<trackingResponse> call, Response<trackingResponse> response) {
                        if (isFinishing() || isDestroyed()) return;
                        if (response.code() == 401 || response.code() == 403) {
                            Toast.makeText(SchedulingDetailActivity.this, "Tu sesión expiró. Vuelve a ingresar.", Toast.LENGTH_LONG).show();
                            session.clear();
                            Intent intent = new Intent(SchedulingDetailActivity.this, loginActivity.class);
                            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(intent);
                            finish();
                            return;
                        }
                        if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                            // Por ejemplo, alguien quedó sin marcar o el vehículo ya no está operativo.
                            dialogs.confirm(SchedulingDetailActivity.this, R.drawable.ic_alert, R.color.amber_500,
                                    "No se pudo iniciar",
                                    apiErrors.message(response, "El servidor respondió con un error (" + response.code() + ")."),
                                    "Aceptar", null, null);
                            btnStart.setText("Iniciar recorrido");
                            load();
                            return;
                        }

                        trackingRoute r = response.body().data;
                        TrackingStore.get().reset(routeId);
                        TrackingStore.get().seed(routeId, r.paths, r.min_distance);
                        TrackingService.start(SchedulingDetailActivity.this, routeId);
                        openTracking(routeId);
                    }

                    @Override
                    public void onFailure(Call<trackingResponse> call, Throwable t) {
                        if (isFinishing() || isDestroyed()) return;
                        Toast.makeText(SchedulingDetailActivity.this,
                                "No se pudo conectar con el servidor. Inténtalo de nuevo.", Toast.LENGTH_LONG).show();
                        btnStart.setText("Iniciar recorrido");
                        btnStart.setEnabled(true);
                    }
                });
    }

    private void openTracking(int routeId) {
        Intent intent = new Intent(this, TrackingActivity.class);
        intent.putExtra(TrackingActivity.EXTRA_ROUTE_ID, routeId);
        startActivity(intent);
    }

    // ---------------------------------------------------------------- Utilidades

    private void applyInsets() {
        View header = findViewById(R.id.header);
        View bar = findViewById(R.id.bottomBar);
        View root = findViewById(R.id.root);
        int headerTop = header.getPaddingTop();
        int barBottom = bar.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, 0);
            header.setPadding(header.getPaddingLeft(), headerTop + bars.top,
                    header.getPaddingRight(), header.getPaddingBottom());
            // La barra inferior queda sobre la de navegación; si está oculta, el contenido usa ese espacio.
            bar.setPadding(bar.getPaddingLeft(), bar.getPaddingTop(),
                    bar.getPaddingRight(), barBottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
