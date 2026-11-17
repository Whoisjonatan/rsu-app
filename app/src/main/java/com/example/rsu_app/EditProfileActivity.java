package com.example.rsu_app;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.profileRequest;
import com.example.rsu_app.model.profileResponse;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.auth;
import com.example.rsu_app.util.sessionManager;
import com.example.rsu_app.util.ui;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Ciudadano › Editar sus datos y su zona. El DNI no se cambia. */
public class EditProfileActivity extends AppCompatActivity {

    public static final String EXTRA_ZONE_CHANGED = "zone_changed";

    private sessionManager session;
    private TextInputLayout tilName, tilLastname, tilEmail, tilPhone;
    private TextInputEditText etName, etLastname, etEmail, etPhone;
    private MaterialButton btnSave;
    private int zoneId;
    private String zoneName;

    private final ActivityResultLauncher<Intent> zonePicker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                zoneId = result.getData().getIntExtra(ZonePickerActivity.EXTRA_ZONE_ID, zoneId);
                zoneName = result.getData().getStringExtra(ZonePickerActivity.EXTRA_ZONE_NAME);
                ((TextView) findViewById(R.id.tvZone)).setText(zoneName);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        session = new sessionManager(this);
        setContentView(R.layout.activity_edit_profile);
        applyInsets();

        tilName = findViewById(R.id.tilName);
        tilLastname = findViewById(R.id.tilLastname);
        tilEmail = findViewById(R.id.tilEmail);
        tilPhone = findViewById(R.id.tilPhone);
        etName = findViewById(R.id.etName);
        etLastname = findViewById(R.id.etLastname);
        etEmail = findViewById(R.id.etEmail);
        etPhone = findViewById(R.id.etPhone);
        btnSave = findViewById(R.id.btnSave);

        ((TextView) findViewById(R.id.tvDni)).setText("DNI " + session.getDni() + " · no se puede cambiar");
        etName.setText(session.getName());
        etLastname.setText(session.getLastname());
        etEmail.setText(session.getEmail());
        etPhone.setText(session.getPhone());
        zoneId = session.getZoneId();
        zoneName = session.getZoneName();
        ((TextView) findViewById(R.id.tvZone)).setText(ui.isBlank(zoneName) ? "Elegir zona" : zoneName);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.zoneField).setOnClickListener(v -> {
            Intent intent = new Intent(this, ZonePickerActivity.class);
            intent.putExtra(ZonePickerActivity.EXTRA_ZONE_ID, zoneId);
            zonePicker.launch(intent);
        });
        btnSave.setOnClickListener(v -> save());
    }

    private void save() {
        for (TextInputLayout t : new TextInputLayout[]{tilName, tilLastname, tilEmail, tilPhone}) t.setError(null);
        findViewById(R.id.tvError).setVisibility(View.GONE);
        String name = text(etName), lastname = text(etLastname), email = text(etEmail), phone = text(etPhone);

        boolean ok = true;
        if (name.isEmpty()) { tilName.setError("Ingresa tus nombres."); ok = false; }
        if (lastname.isEmpty()) { tilLastname.setError("Ingresa tus apellidos."); ok = false; }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) { tilEmail.setError("Ingresa un correo válido."); ok = false; }
        if (zoneId == 0) { showError("Elige tu zona."); ok = false; }
        if (!ok) return;

        final int previousZone = session.getZoneId();
        btnSave.setEnabled(false);
        btnSave.setText("Guardando…");
        apiClient.getService().updateProfile(auth.bearer(this), new profileRequest(name, lastname, email, phone.isEmpty() ? null : phone, zoneId))
                .enqueue(new Callback<profileResponse>() {
                    @Override
                    public void onResponse(Call<profileResponse> call, Response<profileResponse> response) {
                        btnSave.setEnabled(true);
                        btnSave.setText("Guardar cambios");
                        if (response.code() == 401 || response.code() == 403) {
                            auth.expired(EditProfileActivity.this);
                            return;
                        }
                        if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                            session.saveUser(response.body().data);
                            setResult(RESULT_OK, new Intent().putExtra(EXTRA_ZONE_CHANGED, previousZone != zoneId));
                            finish();
                            return;
                        }
                        boolean any = false;
                        any |= field(response, "name", tilName);
                        any |= field(response, "lastname", tilLastname);
                        any |= field(response, "email", tilEmail);
                        any |= field(response, "phone", tilPhone);
                        String zone = apiErrors.field(response, "zone_id");
                        if (zone != null) { showError(zone); any = true; }
                        if (!any) showError(apiErrors.message(response, "No se pudieron guardar los cambios."));
                    }

                    @Override
                    public void onFailure(Call<profileResponse> call, Throwable t) {
                        btnSave.setEnabled(true);
                        btnSave.setText("Guardar cambios");
                        showError("No se pudo conectar con el servidor.");
                    }
                });
    }

    private boolean field(Response<?> response, String name, TextInputLayout til) {
        String error = apiErrors.field(response, name);
        if (error == null) return false;
        til.setError(error);
        return true;
    }

    private void showError(String message) {
        TextView tv = findViewById(R.id.tvError);
        tv.setText(message);
        tv.setVisibility(View.VISIBLE);
    }

    private static String text(TextInputEditText et) {
        return et.getText() != null ? et.getText().toString().trim() : "";
    }

    private void applyInsets() {
        View header = findViewById(R.id.header);
        View scroll = findViewById(R.id.scroll);
        View root = findViewById(R.id.root);
        int headerTop = header.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, 0, bars.right, 0);
            header.setPadding(header.getPaddingLeft(), headerTop + bars.top, header.getPaddingRight(), header.getPaddingBottom());
            scroll.setPadding(0, 0, 0, Math.max(bars.bottom, ime.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
