package com.example.rsu_app.citizen;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.example.rsu_app.CitizenActivity;
import com.example.rsu_app.CitizenSchedulingActivity;
import com.example.rsu_app.R;
import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.citizenScheduling;
import com.example.rsu_app.model.citizenSchedulingsResponse;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.auth;
import com.example.rsu_app.util.sessionManager;
import com.example.rsu_app.util.stateView;
import com.example.rsu_app.util.ui;

import java.util.Date;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Ciudadano › Programaciones de su zona, de hoy en adelante. */
public class CitizenSchedulingsFragment extends Fragment implements CitizenActivity.Reloadable {

    private Call<citizenSchedulingsResponse> pending;
    private View root;
    private boolean loadedOnce;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        root = inflater.inflate(R.layout.fragment_citizen_schedulings, container, false);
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

        sessionManager session = new sessionManager(requireContext());
        ((TextView) view.findViewById(R.id.tvGreeting)).setText("Hola, " + session.getName());
        ((TextView) view.findViewById(R.id.tvZone)).setText(ui.isBlank(session.getZoneName()) ? "Sin zona" : session.getZoneName());
        view.findViewById(R.id.btnRefresh).setOnClickListener(v -> reload());
        reload();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // Al volver a la pestaña, el estado de los recorridos pudo cambiar.
        if (!hidden && loadedOnce) reload();
    }

    @Override
    public void onDestroyView() {
        if (pending != null) pending.cancel();
        super.onDestroyView();
    }

    @Override
    public void reload() {
        if (root == null) return;
        if (pending != null) pending.cancel();
        sessionManager session = new sessionManager(requireContext());
        ((TextView) root.findViewById(R.id.tvZone)).setText(ui.isBlank(session.getZoneName()) ? "Sin zona" : session.getZoneName());

        View progress = root.findViewById(R.id.progress);
        View state = root.findViewById(R.id.state);
        LinearLayout list = root.findViewById(R.id.list);
        stateView.hide(state);
        if (list.getChildCount() == 0) progress.setVisibility(View.VISIBLE);

        pending = apiClient.getService().citizenSchedulings(auth.bearer(requireContext()));
        pending.enqueue(new Callback<citizenSchedulingsResponse>() {
            @Override
            public void onResponse(Call<citizenSchedulingsResponse> call, Response<citizenSchedulingsResponse> response) {
                if (!isAdded()) return;
                progress.setVisibility(View.GONE);
                loadedOnce = true;
                if (response.code() == 401 || response.code() == 403) {
                    auth.expired(requireActivity());
                    return;
                }
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    list.removeAllViews();
                    stateView.show(state, R.drawable.ic_alert, "No se pudieron cargar las programaciones",
                            apiErrors.message(response, "El servidor respondió con un error (" + response.code() + ")."),
                            CitizenSchedulingsFragment.this::reload);
                    return;
                }
                render(response.body());
            }

            @Override
            public void onFailure(Call<citizenSchedulingsResponse> call, Throwable t) {
                if (call.isCanceled() || !isAdded()) return;
                progress.setVisibility(View.GONE);
                list.removeAllViews();
                stateView.show(state, R.drawable.ic_wifi_off, "Sin conexión",
                        "No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.",
                        CitizenSchedulingsFragment.this::reload);
            }
        });
    }

    private void render(citizenSchedulingsResponse body) {
        LinearLayout list = root.findViewById(R.id.list);
        list.removeAllViews();
        if (body.zone != null) ((TextView) root.findViewById(R.id.tvZone)).setText(body.zone.name);

        if (body.data.isEmpty()) {
            stateView.show(root.findViewById(R.id.state), R.drawable.ic_calendar, "No hay programaciones",
                    "Cuando el Área de RSU programe la recolección en tu zona, aparecerá aquí.", null);
            return;
        }
        for (citizenScheduling s : body.data) list.addView(card(s, list));
    }

    private View card(citizenScheduling s, ViewGroup parent) {
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.item_citizen_scheduling, parent, false);

        Date date = ui.parseDate(s.date);
        if (date != null) {
            ((TextView) v.findViewById(R.id.tvWeekday)).setText(s.is_today ? "HOY" : ui.shortName("EEE", date));
            ((TextView) v.findViewById(R.id.tvDay)).setText(new java.text.SimpleDateFormat("d", ui.PERU).format(date));
            ((TextView) v.findViewById(R.id.tvMonth)).setText(ui.shortName("MMM", date));
        }
        if (s.is_today) {
            v.findViewById(R.id.dateBox).setBackgroundResource(R.drawable.bg_badge);
            ((TextView) v.findViewById(R.id.tvWeekday)).setTextColor(ContextCompat.getColor(requireContext(), R.color.brand_700));
        }

        ((TextView) v.findViewById(R.id.tvShift)).setText(s.schedule != null ? "Turno " + s.schedule.name : "Sin turno");
        String hours = s.schedule != null ? s.schedule.time_start + " – " + s.schedule.time_end : "—";
        if (s.started_at != null) hours += "  ·  inició " + s.started_at;
        if (s.finished_at != null) hours += ", terminó " + s.finished_at;
        ((TextView) v.findViewById(R.id.tvHours)).setText(hours);

        String vehicle = "Vehículo por asignar";
        if (s.vehicle != null) {
            vehicle = s.vehicle.plate;
            if (!ui.isBlank(s.vehicle.name)) vehicle += " · " + s.vehicle.name;
        }
        ((TextView) v.findViewById(R.id.tvVehicle)).setText(vehicle);

        TextView status = v.findViewById(R.id.tvStatus);
        status.setText(s.route_status_label);
        ui.styleBadge(requireContext(), status, s.route_status_tone);
        v.findViewById(R.id.tvLive).setVisibility("iniciado".equals(s.route_status) ? View.VISIBLE : View.GONE);

        v.setOnClickListener(view -> {
            Intent intent = new Intent(requireContext(), CitizenSchedulingActivity.class);
            intent.putExtra(CitizenSchedulingActivity.EXTRA_ID, s.id);
            startActivity(intent);
        });
        return v;
    }
}
