package com.example.rsu_app;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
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
import com.example.rsu_app.model.finishRequest;
import com.example.rsu_app.model.pathPoint;
import com.example.rsu_app.model.trackingResponse;
import com.example.rsu_app.model.trackingRoute;
import com.example.rsu_app.tracking.TrackingService;
import com.example.rsu_app.tracking.TrackingStore;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.dialogs;
import com.example.rsu_app.util.sessionManager;
import com.example.rsu_app.util.ui;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Cierre del recorrido: el conductor revisa el resumen, escribe una
 * observación si hubo alguna novedad (opcional) y confirma. Al confirmar se registra la hora de
 * fin en el servidor y se detiene el registro de coordenadas.
 */
public class FinishRouteActivity extends AppCompatActivity {

    public static final String EXTRA_ROUTE_ID = "route_id";

    private sessionManager session;
    private int routeId;
    private Call<trackingResponse> pending;
    private boolean submitting;

    private TextInputLayout tilObservation;
    private TextInputEditText etObservation;
    private MaterialButton btnFinish;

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

        setContentView(R.layout.activity_finish_route);
        applyInsets();

        tilObservation = findViewById(R.id.tilObservation);
        etObservation = findViewById(R.id.etObservation);
        btnFinish = findViewById(R.id.btnFinish);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        btnFinish.setOnClickListener(v -> confirmFinish());
        etObservation.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                tilObservation.setError(null);
                updateButton();
            }
        });

        load();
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
                    sessionExpired();
                    return;
                }
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    Toast.makeText(FinishRouteActivity.this,
                            apiErrors.message(response, "No se pudo cargar el recorrido."), Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                trackingRoute r = response.body().data;
                if (!"iniciado".equals(r.status)) {
                    TrackingService.stop(FinishRouteActivity.this);
                    Toast.makeText(FinishRouteActivity.this, "Este recorrido ya no está en curso.", Toast.LENGTH_LONG).show();
                    goHome();
                    return;
                }
                render(r);
            }

            @Override
            public void onFailure(Call<trackingResponse> call, Throwable t) {
                if (call.isCanceled()) return;
                Toast.makeText(FinishRouteActivity.this,
                        "No se pudo conectar con el servidor. Inténtalo de nuevo.", Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    private void render(trackingRoute r) {
        LinearLayout list = findViewById(R.id.detailList);
        list.removeAllViews();

        addDetail(list, R.drawable.ic_map_pin, "Zona", r.zone, true);
        if (!ui.isBlank(r.route)) addDetail(list, R.drawable.ic_route, "Ruta", r.route, false);

        String vehicle = null;
        if (r.vehicle != null) {
            vehicle = TrackingActivity.vehicleLabel(r);
            if (!ui.isBlank(r.vehicle.plate) && !r.vehicle.plate.equals(vehicle)) vehicle += " (" + r.vehicle.plate + ")";
        }
        addDetail(list, R.drawable.ic_truck_small, "Vehículo", vehicle, false);

        String helpers = null;
        if (r.helpers != null && !r.helpers.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (String n : r.helpers) names.add(ui.prettyName(n));
            helpers = TextUtils.join("\n", names);
        }
        addDetail(list, R.drawable.ic_users, "Ayudantes", helpers, false);

        String shift = r.schedule != null
                ? r.schedule.name + " (" + r.schedule.time_start + " - " + r.schedule.time_end + ")"
                : null;
        addDetail(list, R.drawable.ic_clock, "Turno", shift, false);
        addDetail(list, R.drawable.ic_calendar, "Fecha y hora de inicio", dateTime(r.started_at), false);

        int points = r.paths != null ? r.paths.size() : 0;
        int unsent = unsentPoints().size();
        addDetail(list, R.drawable.ic_route, "Ubicaciones registradas",
                (points + unsent) + ((points + unsent) == 1 ? " punto" : " puntos"), false);

        TextView pendingInfo = findViewById(R.id.tvPending);
        if (unsent > 0) {
            pendingInfo.setText("Hay " + unsent + (unsent == 1 ? " ubicación" : " ubicaciones")
                    + " sin enviar: se enviarán al finalizar.");
            pendingInfo.setVisibility(View.VISIBLE);
        } else {
            pendingInfo.setVisibility(View.GONE);
        }

        findViewById(R.id.content).setVisibility(View.VISIBLE);
        updateButton();
    }

    private void addDetail(LinearLayout parent, @DrawableRes int icon, String label, String value, boolean bold) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_detail_row, parent, false);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.label)).setText(label);
        TextView tv = row.findViewById(R.id.value);
        if (ui.isBlank(value)) {
            tv.setText("No asignado");
            tv.setTextColor(ContextCompat.getColor(this, R.color.stone_400));
        } else {
            tv.setText(value);
            if (bold) tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        }
        parent.addView(row);
    }

    /** "2026-10-30 06:15:00" → "30/10/2026 - 06:15". */
    private static String dateTime(String value) {
        if (value == null || value.length() < 16) return null;
        return value.substring(8, 10) + "/" + value.substring(5, 7) + "/" + value.substring(0, 4)
                + " - " + value.substring(11, 16);
    }

    /** Ubicaciones que el servicio tomó pero aún no llegaron al servidor. */
    private List<pathPoint> unsentPoints() {
        TrackingStore store = TrackingStore.get();
        return store.getRouteId() == routeId ? new ArrayList<>(store.getPending()) : new ArrayList<>();
    }

    private String observation() {
        return etObservation.getText() != null ? etObservation.getText().toString().trim() : "";
    }

    private void updateButton() {
        btnFinish.setEnabled(!submitting && findViewById(R.id.content).getVisibility() == View.VISIBLE);
    }

    // ---------------------------------------------------------------- Finalizar

    private void confirmFinish() {
        hideKeyboard();
        dialogs.confirm(this, R.drawable.ic_check, R.color.green_600,
                "¿Finalizar recorrido?",
                "Una vez confirmado, se registrará la hora de finalización y se detendrá el registro de coordenadas.",
                "Aceptar", "Cancelar", this::submit);
    }

    private void submit() {
        submitting = true;
        btnFinish.setText("Finalizando…");
        updateButton();

        List<pathPoint> unsent = unsentPoints();
        pending = apiClient.getService().finishRoute("Bearer " + session.getToken(), routeId,
                new finishRequest(observation().isEmpty() ? null : observation(), unsent.isEmpty() ? null : unsent));
        pending.enqueue(new Callback<trackingResponse>() {
            @Override
            public void onResponse(Call<trackingResponse> call, Response<trackingResponse> response) {
                if (response.code() == 401 || response.code() == 403) {
                    sessionExpired();
                    return;
                }
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    finished(response.body().data);
                    return;
                }
                if (response.code() == 409) {
                    // Ya lo cerraron desde el panel: igual hay que dejar de registrar.
                    stopTracking();
                    Toast.makeText(FinishRouteActivity.this,
                            apiErrors.message(response, "El recorrido ya no está en curso."), Toast.LENGTH_LONG).show();
                    goHome();
                    return;
                }
                String fieldError = apiErrors.field(response, "observation");
                if (fieldError != null) {
                    tilObservation.setError(fieldError);
                } else {
                    Toast.makeText(FinishRouteActivity.this,
                            apiErrors.message(response, "No se pudo finalizar el recorrido (" + response.code() + ")."),
                            Toast.LENGTH_LONG).show();
                }
                resetButton();
            }

            @Override
            public void onFailure(Call<trackingResponse> call, Throwable t) {
                if (call.isCanceled()) return;
                Toast.makeText(FinishRouteActivity.this,
                        "No se pudo conectar con el servidor. El recorrido sigue en curso; inténtalo de nuevo.",
                        Toast.LENGTH_LONG).show();
                resetButton();
            }
        });
    }

    private void resetButton() {
        submitting = false;
        btnFinish.setText("Finalizar recorrido");
        updateButton();
    }

    private void finished(trackingRoute r) {
        stopTracking();
        String time = r.finished_at != null && r.finished_at.length() >= 16 ? r.finished_at.substring(11, 16) : null;
        int points = r.paths != null ? r.paths.size() : 0;
        String message = "El recorrido se cerró correctamente"
                + (time != null ? " a las " + time : "") + ". Se registraron "
                + points + (points == 1 ? " ubicación." : " ubicaciones.");
        dialogs.confirm(this, R.drawable.ic_check, R.color.green_600,
                "Recorrido finalizado", message, "Aceptar", null, this::goHome);
    }

    private void stopTracking() {
        TrackingService.stop(this);
        TrackingStore.get().reset(0);
    }

    // ---------------------------------------------------------------- Utilidades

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

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etObservation.getWindowToken(), 0);
        etObservation.clearFocus();
    }

    private void applyInsets() {
        View header = findViewById(R.id.header);
        View bar = findViewById(R.id.bottomBar);
        View root = findViewById(R.id.root);
        int headerTop = header.getPaddingTop();
        int barBottom = bar.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, 0, bars.right, 0);
            header.setPadding(header.getPaddingLeft(), headerTop + bars.top,
                    header.getPaddingRight(), header.getPaddingBottom());
            // Con el teclado abierto el botón sube por encima de él.
            bar.setPadding(bar.getPaddingLeft(), bar.getPaddingTop(),
                    bar.getPaddingRight(), barBottom + Math.max(bars.bottom, ime.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
