package com.example.rsu_app;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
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
import com.example.rsu_app.model.scheduling;
import com.example.rsu_app.model.schedulingsResponse;
import com.example.rsu_app.util.sessionManager;
import com.example.rsu_app.util.truckAnimation;
import com.example.rsu_app.util.ui;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends AppCompatActivity {

    private sessionManager session;
    private LinearLayout list, stateCard;
    private View progress;
    private Call<schedulingsResponse> pending;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Iconos claros sobre la cabecera verde; la barra de navegación sobre crema.
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        session = new sessionManager(this);
        // Solo el personal conductor puede usar la app por ahora.
        if (!session.isLoggedIn() || !session.isDriver()) {
            logout();
            return;
        }

        setContentView(R.layout.activity_main);
        applyInsets();

        String role = session.getUserTypeName();
        ((TextView) findViewById(R.id.tvRole)).setText(role.isEmpty() ? "Conductor" : role);
        ((TextView) findViewById(R.id.tvGreeting)).setText(greeting() + ",");
        ((TextView) findViewById(R.id.tvName)).setText(displayName());
        setOrMissing(findViewById(R.id.tvDni), session.getDni());
        setOrMissing(findViewById(R.id.tvLicense), session.getLicense());
        ((TextView) findViewById(R.id.tvDate)).setText("Hoy es " + ui.longDate(new Date()));

        list = findViewById(R.id.schedulingList);
        stateCard = findViewById(R.id.stateCard);
        progress = findViewById(R.id.progress);

        findViewById(R.id.btnLogout).setOnClickListener(v -> confirmLogout());
        findViewById(R.id.cardHistory).setOnClickListener(v -> startActivity(new Intent(this, HistoryActivity.class)));
        findViewById(R.id.btnRefresh).setOnClickListener(v -> loadSchedulings());
        findViewById(R.id.btnRetry).setOnClickListener(v -> loadSchedulings());

        loadSchedulings();
    }

    @Override
    protected void onStart() {
        super.onStart();
        truckAnimation.start(findViewById(R.id.ivTruck));
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        // Al volver a la app, la programación pudo cambiar en el panel.
        if (list != null) loadSchedulings();
    }

    @Override
    protected void onStop() {
        truckAnimation.stop(findViewById(R.id.ivTruck));
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (pending != null) pending.cancel();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- Datos

    private void loadSchedulings() {
        if (pending != null) pending.cancel();

        // Si ya hay tarjetas se quedan mientras se actualiza; si no, se muestra el indicador.
        stateCard.setVisibility(View.GONE);
        if (list.getChildCount() == 0) progress.setVisibility(View.VISIBLE);

        pending = apiClient.getService().mySchedulings("Bearer " + session.getToken());
        pending.enqueue(new Callback<schedulingsResponse>() {
            @Override
            public void onResponse(Call<schedulingsResponse> call, Response<schedulingsResponse> response) {
                progress.setVisibility(View.GONE);
                if (response.code() == 401 || response.code() == 403) {
                    // Token vencido o revocado, o la cuenta dejó de ser de conductor.
                    Toast.makeText(MainActivity.this, "Tu sesión expiró. Vuelve a ingresar.", Toast.LENGTH_LONG).show();
                    logout();
                    return;
                }
                if (!response.isSuccessful() || response.body() == null) {
                    showError("El servidor respondió con un error (" + response.code() + ").");
                    return;
                }
                render(response.body().data);
            }

            @Override
            public void onFailure(Call<schedulingsResponse> call, Throwable t) {
                if (call.isCanceled()) return;
                progress.setVisibility(View.GONE);
                showError("No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.");
            }
        });
    }

    private void render(List<scheduling> items) {
        list.removeAllViews();

        if (items == null || items.isEmpty()) {
            showState(R.drawable.ic_calendar, "No tienes programaciones",
                    "Cuando el Área de RSU te programe un recorrido, aparecerá aquí.", false);
            return;
        }

        List<scheduling> today = new ArrayList<>();
        List<scheduling> upcoming = new ArrayList<>();
        for (scheduling s : items) (s.is_today ? today : upcoming).add(s);

        addSection("Hoy", today.isEmpty() ? "No tienes recorridos programados para hoy." : null);
        for (scheduling s : today) list.addView(card(s));

        if (!upcoming.isEmpty()) {
            addSection("Próximas", null);
            for (scheduling s : upcoming) list.addView(card(s));
        }
    }

    private void showError(String message) {
        // Si ya había datos en pantalla se conservan y solo se avisa.
        if (list.getChildCount() > 0) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            return;
        }
        showState(R.drawable.ic_wifi_off, "No se pudieron cargar tus programaciones", message, true);
    }

    private void showState(@DrawableRes int icon, String title, String message, boolean retry) {
        ((ImageView) findViewById(R.id.stateIcon)).setImageResource(icon);
        ((TextView) findViewById(R.id.stateTitle)).setText(title);
        ((TextView) findViewById(R.id.stateMessage)).setText(message);
        findViewById(R.id.btnRetry).setVisibility(retry ? View.VISIBLE : View.GONE);
        stateCard.setVisibility(View.VISIBLE);
    }

    // ---------------------------------------------------------------- Vistas

    private void addSection(String title, String emptyMessage) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextAppearance(R.style.TextAppearance_Rsu_Label);
        tv.setTextColor(ContextCompat.getColor(this, R.color.stone_500));
        tv.setPadding(ui.dp(this, 4), ui.dp(this, 18), 0, ui.dp(this, 2));
        list.addView(tv);

        if (emptyMessage != null) {
            TextView empty = new TextView(this);
            empty.setText(emptyMessage);
            empty.setTextColor(ContextCompat.getColor(this, R.color.stone_500));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            empty.setBackgroundResource(R.drawable.bg_card);
            empty.setPadding(ui.dp(this, 16), ui.dp(this, 16), ui.dp(this, 16), ui.dp(this, 16));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(this, 10);
            list.addView(empty, lp);
        }
    }

    private View card(scheduling s) {
        View v = LayoutInflater.from(this).inflate(R.layout.item_scheduling, list, false);

        // Fecha: la de hoy se destaca en verde, como el botón primario del panel.
        Date date = ui.parseDate(s.date);
        TextView weekday = v.findViewById(R.id.tvWeekday);
        TextView day = v.findViewById(R.id.tvDay);
        TextView month = v.findViewById(R.id.tvMonth);
        if (date != null) {
            weekday.setText(ui.shortName("EEE", date));
            day.setText(new SimpleDateFormat("d", ui.PERU).format(date));
            month.setText(ui.shortName("MMM", date));
        }
        if (s.is_today) {
            v.setBackgroundResource(R.drawable.bg_card_today);
            GradientDrawable box = new GradientDrawable();
            box.setColor(ContextCompat.getColor(this, R.color.brand_600));
            box.setCornerRadius(ui.dp(this, 10));
            v.findViewById(R.id.dateBox).setBackground(box);
            weekday.setTextColor(ContextCompat.getColor(this, R.color.brand_200));
            day.setTextColor(ContextCompat.getColor(this, R.color.cream_50));
            month.setTextColor(ContextCompat.getColor(this, R.color.brand_200));
        }

        // Turno
        TextView shift = v.findViewById(R.id.tvShift);
        TextView time = v.findViewById(R.id.tvTime);
        if (s.schedule != null) {
            shift.setText("Turno " + s.schedule.name);
            time.setText(s.schedule.time_start + " – " + s.schedule.time_end);
        } else {
            shift.setText("Sin turno");
            time.setText("—");
        }

        // Estado del recorrido de ese día, con el color del badge del panel.
        TextView status = v.findViewById(R.id.tvStatus);
        status.setText(s.route_status_label);
        ui.styleBadge(this, status, s.route_status_tone);

        // Zona y ruta
        String zone = s.zone != null ? s.zone : "Sin zona";
        if (s.route != null && !s.route.isEmpty()) zone += " · " + s.route;
        ((TextView) v.findViewById(R.id.tvZone)).setText(zone);

        // Vehículo
        String vehicle = "Sin vehículo";
        if (s.vehicle != null) {
            vehicle = s.vehicle.plate;
            String name = s.vehicle.name != null && !s.vehicle.name.isEmpty() ? s.vehicle.name : s.vehicle.code;
            if (name != null && !name.isEmpty()) vehicle += " · " + name;
        }
        ((TextView) v.findViewById(R.id.tvVehicle)).setText(vehicle);

        // Ayudantes
        TextView helpers = v.findViewById(R.id.tvHelpers);
        if (s.helpers == null || s.helpers.isEmpty()) {
            helpers.setText("Sin ayudantes asignados");
            helpers.setTextColor(ContextCompat.getColor(this, R.color.stone_400));
        } else {
            helpers.setText(ui.joinNames(s.helpers));
        }

        // Motivo de bloqueo
        if (s.block_reason != null && !s.block_reason.isEmpty()) {
            v.findViewById(R.id.blockBox).setVisibility(View.VISIBLE);
            ((TextView) v.findViewById(R.id.tvBlock)).setText(s.block_reason);
        }

        // Código y estado de la programación (Activa / Reprogramada / Finalizada)
        String footer = s.code != null ? s.code : "";
        if (s.status_label != null && !"activa".equals(s.status)) {
            footer += (footer.isEmpty() ? "" : " · ") + s.status_label;
        }
        footer += (footer.isEmpty() ? "" : "  ·  ") + "Ver detalle ›";
        ((TextView) v.findViewById(R.id.tvCode)).setText(footer);

        // Al tocarla se abre el detalle con la asistencia y el inicio del recorrido.
        v.setOnClickListener(view -> {
            Intent intent = new Intent(this, SchedulingDetailActivity.class);
            intent.putExtra(SchedulingDetailActivity.EXTRA_ID, s.id);
            startActivity(intent);
        });

        return v;
    }

    // ---------------------------------------------------------------- Utilidades

    /** La cabecera verde se extiende bajo la barra de estado; el contenido no queda tapado. */
    private void applyInsets() {
        View header = findViewById(R.id.header);
        View content = findViewById(R.id.content);
        int headerTop = header.getPaddingTop();
        int contentBottom = content.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, 0);
            header.setPadding(header.getPaddingLeft(), headerTop + bars.top,
                    header.getPaddingRight(), header.getPaddingBottom());
            content.setPadding(content.getPaddingLeft(), content.getPaddingTop(),
                    content.getPaddingRight(), contentBottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void setOrMissing(TextView tv, String value) {
        if (value == null || value.trim().isEmpty()) {
            tv.setText("No registrado");
            tv.setTextColor(ContextCompat.getColor(this, R.color.brand_200));
            tv.setTypeface(null, android.graphics.Typeface.NORMAL);
        } else {
            tv.setText(value);
        }
    }

    /** "Nombre Apellido"; full_name viene como "Apellido, Nombre". */
    private String displayName() {
        String name = (session.getName() + " " + session.getLastname()).trim();
        return name.isEmpty() ? session.getFullName() : name;
    }


    private static String greeting() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour >= 5 && hour < 12) return "Buenos días";
        if (hour >= 12 && hour < 19) return "Buenas tardes";
        return "Buenas noches";
    }





    private void confirmLogout() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Cerrar sesión")
                .setMessage(com.example.rsu_app.tracking.TrackingService.activeRoute(this) > 0
                        ? "Tienes un recorrido en curso: si sales se detendrá el registro de ubicación. ¿Salir de todos modos?"
                        : "¿Seguro que quieres salir de la aplicación?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Cerrar sesión", (d, w) -> logout())
                .show();
    }

    private void logout() {
        // Sin sesión no se puede seguir enviando la ubicación del recorrido.
        com.example.rsu_app.tracking.TrackingService.stop(this);
        session.clear();
        Intent intent = new Intent(this, loginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
