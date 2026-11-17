package com.example.rsu_app.citizen;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.example.rsu_app.CitizenActivity;
import com.example.rsu_app.CitizenRouteActivity;
import com.example.rsu_app.R;
import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.citizenHistoryResponse;
import com.example.rsu_app.model.citizenRoute;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.auth;
import com.example.rsu_app.util.stateView;
import com.example.rsu_app.util.ui;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Ciudadano › Mis recorridos: los recorridos realizados en su zona, del más
 * reciente al más antiguo, con la calificación y el comentario que dejó.
 */
public class CitizenHistoryFragment extends Fragment implements CitizenActivity.Reloadable {

    private Call<citizenHistoryResponse> pending;
    private View root;
    private int page, lastPage = 1;
    private boolean loadedOnce;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        root = inflater.inflate(R.layout.fragment_citizen_history, container, false);
        return root;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        View header = view.findViewById(R.id.header);
        int top = header.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(header, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(v.getPaddingLeft(), top + bars.top, v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
        ViewCompat.requestApplyInsets(view);

        view.findViewById(R.id.btnRefresh).setOnClickListener(v -> reload());
        view.findViewById(R.id.btnMore).setOnClickListener(v -> load(page + 1));
        reload();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && loadedOnce) reload();
    }

    @Override
    public void onResume() {
        super.onResume();
        // Al volver del detalle pudo haber calificado.
        if (loadedOnce && !isHidden()) reload();
    }

    @Override
    public void onDestroyView() {
        if (pending != null) pending.cancel();
        super.onDestroyView();
    }

    @Override
    public void reload() {
        if (root == null) return;
        page = 0;
        load(1);
    }

    private void load(int nextPage) {
        if (pending != null) pending.cancel();
        View progress = root.findViewById(R.id.progress);
        View state = root.findViewById(R.id.state);
        LinearLayout list = root.findViewById(R.id.list);
        stateView.hide(state);
        root.findViewById(R.id.btnMore).setVisibility(View.GONE);
        if (list.getChildCount() == 0) progress.setVisibility(View.VISIBLE);

        pending = apiClient.getService().citizenHistory(auth.bearer(requireContext()), nextPage);
        pending.enqueue(new Callback<citizenHistoryResponse>() {
            @Override
            public void onResponse(Call<citizenHistoryResponse> call, Response<citizenHistoryResponse> response) {
                if (!isAdded()) return;
                progress.setVisibility(View.GONE);
                loadedOnce = true;
                if (response.code() == 401 || response.code() == 403) {
                    auth.expired(requireActivity());
                    return;
                }
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    list.removeAllViews();
                    stateView.show(state, R.drawable.ic_alert, "No se pudo cargar tu historial",
                            apiErrors.message(response, "El servidor respondió con un error (" + response.code() + ")."),
                            CitizenHistoryFragment.this::reload);
                    return;
                }
                render(response.body(), nextPage == 1);
            }

            @Override
            public void onFailure(Call<citizenHistoryResponse> call, Throwable t) {
                if (call.isCanceled() || !isAdded()) return;
                progress.setVisibility(View.GONE);
                if (list.getChildCount() > 0 && nextPage > 1) {
                    Toast.makeText(requireContext(), "No se pudo conectar con el servidor.", Toast.LENGTH_LONG).show();
                    root.findViewById(R.id.btnMore).setVisibility(View.VISIBLE);
                    return;
                }
                list.removeAllViews();
                stateView.show(state, R.drawable.ic_wifi_off, "Sin conexión",
                        "No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.",
                        CitizenHistoryFragment.this::reload);
            }
        });
    }

    private void render(citizenHistoryResponse body, boolean replace) {
        LinearLayout list = root.findViewById(R.id.list);
        if (replace) list.removeAllViews();
        page = body.current_page;
        lastPage = body.last_page;

        ((TextView) root.findViewById(R.id.tvSubtitle)).setText(
                (body.total == 1 ? "1 recorrido" : body.total + " recorridos")
                        + (body.zone != null ? " en la zona " + body.zone.name : ""));

        if (body.total == 0) {
            stateView.show(root.findViewById(R.id.state), R.drawable.ic_history, "Aún no hay recorridos",
                    "Cuando el camión recorra tu zona, aparecerá aquí y podrás calificar el servicio.", null);
            return;
        }
        for (citizenRoute r : body.data) list.addView(card(r, list));
        root.findViewById(R.id.btnMore).setVisibility(page < lastPage ? View.VISIBLE : View.GONE);
    }

    private View card(citizenRoute r, ViewGroup parent) {
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.item_citizen_route, parent, false);
        boolean live = "iniciado".equals(r.status);

        Date date = ui.parseDate(r.date);
        ((TextView) v.findViewById(R.id.tvDate)).setText(date != null ? ui.capitalize(ui.longDate(date)) : r.date);
        List<String> parts = new ArrayList<>();
        if (r.schedule != null) parts.add("Turno " + r.schedule.name);
        if (r.vehicle != null && !ui.isBlank(r.vehicle.plate)) parts.add(r.vehicle.plate);
        if (!ui.isBlank(r.code)) parts.add(r.code);
        ((TextView) v.findViewById(R.id.tvSubtitle)).setText(android.text.TextUtils.join(" · ", parts));

        TextView status = v.findViewById(R.id.tvStatus);
        status.setText(live ? "En curso" : r.status_label);
        ui.styleBadge(requireContext(), status, live ? "live" : "blue");

        String start = ui.hourOf(r.started_at), end = ui.hourOf(r.finished_at);
        ((TextView) v.findViewById(R.id.tvTimes)).setText((start != null ? start : "—") + " – " + (live ? "en curso" : (end != null ? end : "—")));
        ((TextView) v.findViewById(R.id.tvDuration)).setText(ui.duration(r.elapsed_seconds));
        ((TextView) v.findViewById(R.id.tvDistance)).setText(ui.distance(r.distance_meters));

        View ratingRow = v.findViewById(R.id.ratingRow);
        View cta = v.findViewById(R.id.tvRateCta);
        if (r.my_rating != null) {
            ((TextView) v.findViewById(R.id.tvStars)).setText(ui.stars(r.my_rating.stars));
            ((TextView) v.findViewById(R.id.tvComment)).setText(ui.isBlank(r.my_rating.comment) ? "Sin comentario" : "“" + r.my_rating.comment + "”");
            ratingRow.setVisibility(View.VISIBLE);
            cta.setVisibility(View.GONE);
        } else {
            ratingRow.setVisibility(View.GONE);
            cta.setVisibility(r.can_rate ? View.VISIBLE : View.GONE);
        }

        v.setOnClickListener(view -> {
            Intent intent = new Intent(requireContext(), CitizenRouteActivity.class);
            intent.putExtra(CitizenRouteActivity.EXTRA_ROUTE_ID, r.id);
            startActivity(intent);
        });
        return v;
    }
}
