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
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.historyResponse;
import com.example.rsu_app.model.historyRoute;
import com.example.rsu_app.util.sessionManager;
import com.example.rsu_app.util.ui;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Mis recorridos: historial de los recorridos que el conductor inició o
 * finalizó, del más reciente al más antiguo, de 15 en 15. Al tocar uno se
 * abre su detalle con el trayecto y la observación.
 */
public class HistoryActivity extends AppCompatActivity {

    private sessionManager session;
    private Call<historyResponse> pending;
    private int page = 0;
    private int lastPage = 1;

    private View progress, stateCard;
    private LinearLayout list;
    private MaterialButton btnMore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        session = new sessionManager(this);
        if (!session.isLoggedIn()) {
            finish();
            return;
        }

        setContentView(R.layout.activity_history);
        applyInsets();

        progress = findViewById(R.id.progress);
        stateCard = findViewById(R.id.stateCard);
        list = findViewById(R.id.list);
        btnMore = findViewById(R.id.btnMore);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnRefresh).setOnClickListener(v -> reload());
        findViewById(R.id.btnRetry).setOnClickListener(v -> reload());
        btnMore.setOnClickListener(v -> load(page + 1));

        reload();
    }

    @Override
    protected void onDestroy() {
        if (pending != null) pending.cancel();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- Datos

    private void reload() {
        page = 0;
        list.removeAllViews();
        load(1);
    }

    private void load(int nextPage) {
        if (pending != null) pending.cancel();
        stateCard.setVisibility(View.GONE);
        btnMore.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);

        pending = apiClient.getService().history("Bearer " + session.getToken(), nextPage);
        pending.enqueue(new Callback<historyResponse>() {
            @Override
            public void onResponse(Call<historyResponse> call, Response<historyResponse> response) {
                progress.setVisibility(View.GONE);
                if (response.code() == 401 || response.code() == 403) {
                    Toast.makeText(HistoryActivity.this, "Tu sesión expiró. Vuelve a ingresar.", Toast.LENGTH_LONG).show();
                    session.clear();
                    Intent intent = new Intent(HistoryActivity.this, loginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                    return;
                }
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    showState(true, "No se pudo cargar el historial",
                            "El servidor respondió con un error (" + response.code() + ").");
                    return;
                }
                render(response.body());
            }

            @Override
            public void onFailure(Call<historyResponse> call, Throwable t) {
                if (call.isCanceled()) return;
                progress.setVisibility(View.GONE);
                if (list.getChildCount() > 0) {
                    Toast.makeText(HistoryActivity.this, "No se pudo conectar con el servidor.", Toast.LENGTH_LONG).show();
                    btnMore.setVisibility(page < lastPage ? View.VISIBLE : View.GONE);
                    return;
                }
                showState(true, "No se pudo cargar el historial",
                        "No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.");
            }
        });
    }

    private void render(historyResponse body) {
        page = body.current_page;
        lastPage = body.last_page;

        ((TextView) findViewById(R.id.tvTotal)).setText(
                body.total == 1 ? "1 recorrido" : body.total + " recorridos");

        if (body.total == 0) {
            showState(false, "Aún no tienes recorridos",
                    "Cuando inicies un recorrido desde una programación, aparecerá aquí con su trayecto.");
            return;
        }

        for (historyRoute r : body.data) list.addView(card(r));
        btnMore.setVisibility(page < lastPage ? View.VISIBLE : View.GONE);
    }

    private void showState(boolean error, String title, String message) {
        ((ImageView) findViewById(R.id.stateIcon)).setImageResource(error ? R.drawable.ic_wifi_off : R.drawable.ic_history);
        ((TextView) findViewById(R.id.stateTitle)).setText(title);
        ((TextView) findViewById(R.id.stateMessage)).setText(message);
        findViewById(R.id.btnRetry).setVisibility(error ? View.VISIBLE : View.GONE);
        stateCard.setVisibility(View.VISIBLE);
    }

    // ---------------------------------------------------------------- Vistas

    private View card(historyRoute r) {
        View v = LayoutInflater.from(this).inflate(R.layout.item_history, list, false);

        Date date = ui.parseDate(r.date);
        ((TextView) v.findViewById(R.id.tvDate)).setText(date != null ? ui.capitalize(ui.longDate(date)) : r.date);

        List<String> parts = new ArrayList<>();
        if (!ui.isBlank(r.code)) parts.add(r.code);
        if (!ui.isBlank(r.zone)) parts.add(r.zone);
        if (r.vehicle != null && !ui.isBlank(r.vehicle.plate)) parts.add(r.vehicle.plate);
        ((TextView) v.findViewById(R.id.tvSubtitle)).setText(android.text.TextUtils.join(" · ", parts));

        boolean live = "iniciado".equals(r.status);
        TextView status = v.findViewById(R.id.tvStatus);
        status.setText(r.status_label);
        ui.styleBadge(this, status, live ? "live" : "blue");

        String start = ui.hourOf(r.started_at);
        String end = ui.hourOf(r.finished_at);
        ((TextView) v.findViewById(R.id.tvTimes)).setText(
                (start != null ? start : "—") + " – " + (live ? "en curso" : (end != null ? end : "—")));
        ((TextView) v.findViewById(R.id.tvDuration)).setText(ui.duration(r.elapsed_seconds));
        ((TextView) v.findViewById(R.id.tvDistance)).setText(ui.distance(r.distance_meters));

        if (!ui.isBlank(r.observation)) {
            ((TextView) v.findViewById(R.id.tvObservation)).setText("“" + r.observation.trim() + "”");
            v.findViewById(R.id.observationBox).setVisibility(View.VISIBLE);
        }

        v.setOnClickListener(view -> {
            Intent intent = new Intent(this, RouteDetailActivity.class);
            intent.putExtra(RouteDetailActivity.EXTRA_ROUTE_ID, r.id);
            startActivity(intent);
        });
        return v;
    }

    private void applyInsets() {
        View header = findViewById(R.id.header);
        View scroll = findViewById(R.id.scroll);
        View root = findViewById(R.id.root);
        int headerTop = header.getPaddingTop();
        int scrollBottom = scroll.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, 0);
            header.setPadding(header.getPaddingLeft(), headerTop + bars.top,
                    header.getPaddingRight(), header.getPaddingBottom());
            scroll.setPadding(0, 0, 0, scrollBottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
