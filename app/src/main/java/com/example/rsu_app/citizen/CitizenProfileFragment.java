package com.example.rsu_app.citizen;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.example.rsu_app.CitizenActivity;
import com.example.rsu_app.EditProfileActivity;
import com.example.rsu_app.R;
import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.loginActivity;
import com.example.rsu_app.model.messageResponse;
import com.example.rsu_app.model.passwordRequest;
import com.example.rsu_app.model.profileResponse;
import com.example.rsu_app.model.user;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.auth;
import com.example.rsu_app.util.dialogs;
import com.example.rsu_app.util.sessionManager;
import com.example.rsu_app.util.ui;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Date;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Ciudadano › Perfil: sus datos, su zona, editar, cambiar contraseña y salir. */
public class CitizenProfileFragment extends Fragment implements CitizenActivity.Reloadable {

    private View root;
    private Call<profileResponse> pending;

    private final ActivityResultLauncher<Intent> editLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != android.app.Activity.RESULT_OK) return;
                boolean zoneChanged = result.getData() != null && result.getData().getBooleanExtra(EditProfileActivity.EXTRA_ZONE_CHANGED, false);
                reload();
                if (zoneChanged && getActivity() instanceof CitizenActivity) ((CitizenActivity) getActivity()).zoneChanged();
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        root = inflater.inflate(R.layout.fragment_citizen_profile, container, false);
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

        view.findViewById(R.id.btnEdit).setOnClickListener(v -> editLauncher.launch(new Intent(requireContext(), EditProfileActivity.class)));
        view.findViewById(R.id.btnPassword).setOnClickListener(v -> changePassword());
        view.findViewById(R.id.btnLogout).setOnClickListener(v -> confirmLogout());

        renderUser(null, null);
        reload();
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
        pending = apiClient.getService().profile(auth.bearer(requireContext()));
        pending.enqueue(new Callback<profileResponse>() {
            @Override
            public void onResponse(Call<profileResponse> call, Response<profileResponse> response) {
                if (!isAdded()) return;
                if (response.code() == 401 || response.code() == 403) {
                    auth.expired(requireActivity());
                    return;
                }
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    new sessionManager(requireContext()).saveUser(response.body().data);
                    renderUser(response.body().data, response.body().stats);
                }
            }

            @Override
            public void onFailure(Call<profileResponse> call, Throwable t) {
                // Sin conexión se muestran los datos guardados en el teléfono.
            }
        });
    }

    /** Con u == null usa los datos guardados en la sesión. */
    private void renderUser(user u, profileResponse.Stats stats) {
        sessionManager s = new sessionManager(requireContext());
        String name = u != null ? u.name : s.getName();
        String lastname = u != null ? u.lastname : s.getLastname();
        String full = ((name != null ? name : "") + " " + (lastname != null ? lastname : "")).trim();
        String zone = u != null && u.zone != null ? u.zone.name : s.getZoneName();

        TextView avatar = root.findViewById(R.id.tvAvatar);
        avatar.setText(ui.initials(full.isEmpty() ? "?" : full));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(ContextCompat.getColor(requireContext(), R.color.cream_100));
        circle.setStroke(ui.dp(requireContext(), 3), ContextCompat.getColor(requireContext(), R.color.brand_300));
        avatar.setBackground(circle);
        ((TextView) root.findViewById(R.id.tvName)).setText(full);
        ((TextView) root.findViewById(R.id.tvRole)).setText("Ciudadano" + (ui.isBlank(zone) ? "" : " · Zona " + zone));

        if (stats != null) {
            ((TextView) root.findViewById(R.id.tvRatings)).setText(String.valueOf(stats.ratings));
            Date since = ui.parseDate(stats.member_since);
            ((TextView) root.findViewById(R.id.tvSince)).setText(since != null
                    ? ui.capitalize(new java.text.SimpleDateFormat("MMM yyyy", ui.PERU).format(since).replace(".", ""))
                    : "—");
        }

        LinearLayout list = root.findViewById(R.id.detailList);
        list.removeAllViews();
        addDetail(list, R.drawable.ic_id_card, "DNI", u != null ? u.dni : s.getDni());
        addDetail(list, R.drawable.ic_mail, "Correo", u != null ? u.email : s.getEmail());
        addDetail(list, R.drawable.ic_user, "Teléfono", u != null ? u.phone : s.getPhone());
        addDetail(list, R.drawable.ic_map_pin, "Zona", zone);
    }

    private void addDetail(LinearLayout parent, @DrawableRes int icon, String label, String value) {
        View row = LayoutInflater.from(requireContext()).inflate(R.layout.item_detail_row, parent, false);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.label)).setText(label);
        TextView tv = row.findViewById(R.id.value);
        if (ui.isBlank(value)) {
            tv.setText("No registrado");
            tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.stone_400));
        } else {
            tv.setText(value);
        }
        parent.addView(row);
    }

    // ---------------------------------------------------------------- Contraseña

    private void changePassword() {
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_password, null, false);
        TextInputLayout tilCurrent = view.findViewById(R.id.tilCurrent);
        TextInputLayout tilNew = view.findViewById(R.id.tilNew);
        TextInputLayout tilConfirm = view.findViewById(R.id.tilConfirm);
        TextInputEditText etCurrent = view.findViewById(R.id.etCurrent);
        TextInputEditText etNew = view.findViewById(R.id.etNew);
        TextInputEditText etConfirm = view.findViewById(R.id.etConfirm);
        MaterialButton save = view.findViewById(R.id.btnSave);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext()).setView(view).create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        view.findViewById(R.id.btnCancel).setOnClickListener(v -> dialog.dismiss());

        save.setOnClickListener(v -> {
            String current = text(etCurrent), next = text(etNew), confirm = text(etConfirm);
            tilCurrent.setError(null);
            tilNew.setError(null);
            tilConfirm.setError(null);
            if (current.isEmpty()) { tilCurrent.setError("Ingresa tu contraseña actual."); return; }
            if (next.length() < 8) { tilNew.setError("Mínimo 8 caracteres."); return; }
            if (!next.equals(confirm)) { tilConfirm.setError("Las contraseñas no coinciden."); return; }

            save.setEnabled(false);
            save.setText("Guardando…");
            apiClient.getService().updatePassword(auth.bearer(requireContext()), new passwordRequest(current, next))
                    .enqueue(new Callback<messageResponse>() {
                        @Override
                        public void onResponse(Call<messageResponse> call, Response<messageResponse> response) {
                            if (!isAdded()) return;
                            if (response.code() == 401 || response.code() == 403) {
                                dialog.dismiss();
                                auth.expired(requireActivity());
                                return;
                            }
                            if (response.isSuccessful()) {
                                dialog.dismiss();
                                Toast.makeText(requireContext(), "Contraseña actualizada.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            String e1 = apiErrors.field(response, "current_password");
                            String e2 = apiErrors.field(response, "password");
                            if (e1 != null) tilCurrent.setError(e1);
                            if (e2 != null) tilNew.setError(e2);
                            if (e1 == null && e2 == null) tilNew.setError(apiErrors.message(response, "No se pudo cambiar la contraseña."));
                            save.setEnabled(true);
                            save.setText("Guardar contraseña");
                        }

                        @Override
                        public void onFailure(Call<messageResponse> call, Throwable t) {
                            if (!isAdded()) return;
                            tilNew.setError("No se pudo conectar con el servidor.");
                            save.setEnabled(true);
                            save.setText("Guardar contraseña");
                        }
                    });
        });
        dialog.show();
    }

    private static String text(TextInputEditText et) {
        return et.getText() != null ? et.getText().toString() : "";
    }

    // ---------------------------------------------------------------- Salir

    private void confirmLogout() {
        dialogs.confirm(requireActivity(), R.drawable.ic_log_out, R.color.red_600,
                "Cerrar sesión", "¿Seguro que quieres salir? Podrás volver a entrar con tu DNI y contraseña.",
                "Cerrar sesión", "Cancelar", () -> {
                    new sessionManager(requireContext()).clear();
                    Intent intent = new Intent(requireContext(), loginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    requireActivity().finish();
                });
    }
}
