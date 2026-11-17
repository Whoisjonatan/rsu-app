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
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.loginResponse;
import com.example.rsu_app.model.registerRequest;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.sessionManager;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Registro de ciudadanos: DNI, nombres, apellidos, correo, contraseña y su
 * zona, que se elige en el mapa ({@link ZonePickerActivity}). Al terminar
 * queda con la sesión iniciada.
 */
public class RegisterActivity extends AppCompatActivity {

    private TextInputLayout tilDni, tilName, tilLastname, tilEmail, tilPassword, tilConfirm;
    private TextInputEditText etDni, etName, etLastname, etEmail, etPassword, etConfirm;
    private MaterialButton btnRegister;
    private int zoneId;
    private String zoneName;

    private final ActivityResultLauncher<Intent> zonePicker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                zoneId = result.getData().getIntExtra(ZonePickerActivity.EXTRA_ZONE_ID, 0);
                zoneName = result.getData().getStringExtra(ZonePickerActivity.EXTRA_ZONE_NAME);
                renderZone();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        applyInsets();

        tilDni = findViewById(R.id.tilDni);
        tilName = findViewById(R.id.tilName);
        tilLastname = findViewById(R.id.tilLastname);
        tilEmail = findViewById(R.id.tilEmail);
        tilPassword = findViewById(R.id.tilPassword);
        tilConfirm = findViewById(R.id.tilConfirm);
        etDni = findViewById(R.id.etDni);
        etName = findViewById(R.id.etName);
        etLastname = findViewById(R.id.etLastname);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        etConfirm = findViewById(R.id.etConfirm);
        btnRegister = findViewById(R.id.btnRegister);

        if (savedInstanceState != null) {
            zoneId = savedInstanceState.getInt("zone_id");
            zoneName = savedInstanceState.getString("zone_name");
        }
        renderZone();

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.zoneField).setOnClickListener(v -> {
            Intent intent = new Intent(this, ZonePickerActivity.class);
            intent.putExtra(ZonePickerActivity.EXTRA_ZONE_ID, zoneId);
            zonePicker.launch(intent);
        });
        btnRegister.setOnClickListener(v -> submit());
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("zone_id", zoneId);
        out.putString("zone_name", zoneName);
    }

    private void renderZone() {
        TextView tv = findViewById(R.id.tvZone);
        TextView hint = findViewById(R.id.tvZoneHint);
        if (zoneId > 0) {
            tv.setText(zoneName);
            tv.setTextColor(ContextCompat.getColor(this, R.color.stone_900));
            tv.setTypeface(null, android.graphics.Typeface.BOLD);
            hint.setText("Toca para cambiarla");
            findViewById(R.id.tvZoneError).setVisibility(View.GONE);
        }
    }

    // ---------------------------------------------------------------- Envío

    private void submit() {
        clearErrors();
        String dni = text(etDni), name = text(etName), lastname = text(etLastname),
                email = text(etEmail), password = raw(etPassword), confirm = raw(etConfirm);

        boolean ok = true;
        if (!dni.matches("\\d{8}")) { tilDni.setError("El DNI debe tener 8 dígitos."); ok = false; }
        if (name.isEmpty()) { tilName.setError("Ingresa tus nombres."); ok = false; }
        if (lastname.isEmpty()) { tilLastname.setError("Ingresa tus apellidos."); ok = false; }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) { tilEmail.setError("Ingresa un correo válido."); ok = false; }
        if (password.length() < 8) { tilPassword.setError("Mínimo 8 caracteres."); ok = false; }
        else if (!password.equals(confirm)) { tilConfirm.setError("Las contraseñas no coinciden."); ok = false; }
        if (zoneId == 0) { zoneError("Elige tu zona en el mapa."); ok = false; }
        if (!ok) return;

        setLoading(true);
        apiClient.getService().register(new registerRequest(dni, name, lastname, email, password, zoneId))
                .enqueue(new Callback<loginResponse>() {
                    @Override
                    public void onResponse(Call<loginResponse> call, Response<loginResponse> response) {
                        setLoading(false);
                        if (response.isSuccessful() && response.body() != null && response.body().user != null) {
                            new sessionManager(RegisterActivity.this).saveSession(response.body().token, response.body().user);
                            Intent intent = new Intent(RegisterActivity.this, CitizenActivity.class);
                            intent.putExtra(CitizenActivity.EXTRA_WELCOME, true);
                            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(intent);
                            finish();
                            return;
                        }
                        if (response.code() == 429) {
                            showError("Demasiados intentos. Espera un minuto e inténtalo de nuevo.");
                            return;
                        }
                        boolean any = false;
                        any |= field(response, "dni", tilDni);
                        any |= field(response, "name", tilName);
                        any |= field(response, "lastname", tilLastname);
                        any |= field(response, "email", tilEmail);
                        any |= field(response, "password", tilPassword);
                        String zone = apiErrors.field(response, "zone_id");
                        if (zone != null) { zoneError(zone); any = true; }
                        if (!any) showError(apiErrors.message(response, "No se pudo crear la cuenta (" + response.code() + ")."));
                    }

                    @Override
                    public void onFailure(Call<loginResponse> call, Throwable t) {
                        setLoading(false);
                        showError("No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.");
                    }
                });
    }

    private boolean field(Response<?> response, String name, TextInputLayout til) {
        String error = apiErrors.field(response, name);
        if (error == null) return false;
        til.setError(error);
        return true;
    }

    private void zoneError(String message) {
        TextView tv = findViewById(R.id.tvZoneError);
        tv.setText(message);
        tv.setVisibility(View.VISIBLE);
    }

    private void clearErrors() {
        for (TextInputLayout t : new TextInputLayout[]{tilDni, tilName, tilLastname, tilEmail, tilPassword, tilConfirm}) t.setError(null);
        findViewById(R.id.tvZoneError).setVisibility(View.GONE);
        findViewById(R.id.tvError).setVisibility(View.GONE);
    }

    private void showError(String message) {
        TextView tv = findViewById(R.id.tvError);
        tv.setText(message);
        tv.setVisibility(View.VISIBLE);
    }

    private void setLoading(boolean loading) {
        btnRegister.setEnabled(!loading);
        btnRegister.setText(loading ? "Creando cuenta…" : "Crear cuenta");
    }

    private static String text(TextInputEditText et) {
        return raw(et).trim();
    }

    private static String raw(TextInputEditText et) {
        return et.getText() != null ? et.getText().toString() : "";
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
