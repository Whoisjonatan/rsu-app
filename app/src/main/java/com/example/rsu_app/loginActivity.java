package com.example.rsu_app;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.loginRequest;
import com.example.rsu_app.model.loginResponse;
import com.example.rsu_app.util.sessionManager;
import com.example.rsu_app.util.truckAnimation;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class loginActivity extends AppCompatActivity {

    private static final String NOT_ALLOWED = "La aplicación es para conductores y ciudadanos registrados";

    private TextInputEditText etUsername, etPassword;
    private MaterialButton btnLogin;
    private CircularProgressIndicator progress;
    private TextView tvError;
    private sessionManager session;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Barras del sistema transparentes con iconos oscuros sobre el fondo crema.
        EdgeToEdge.enable(this,
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        session = new sessionManager(this);
        if (session.isLoggedIn()) {
            // Una sesión guardada de otra función (de antes de esta regla) no sirve.
            if (session.isDriver() || session.isCitizen()) {
                goToMain();
                return;
            }
            session.clear();
        }

        setContentView(R.layout.activity_login);

        // Deja espacio para la barra de estado, la de navegación y el teclado.
        View root = findViewById(R.id.root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        etUsername = findViewById(R.id.etUsername);
        etPassword = findViewById(R.id.etPassword);
        btnLogin = findViewById(R.id.btnLogin);
        progress = findViewById(R.id.progress);
        tvError = findViewById(R.id.tvError);

        btnLogin.setOnClickListener(v -> attemptLogin());
        etPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptLogin();
                return true;
            }
            return false;
        });
        findViewById(R.id.btnForgot).setOnClickListener(v -> showForgotPassword());
        findViewById(R.id.btnRegister).setOnClickListener(v -> startActivity(new Intent(this, RegisterActivity.class)));
    }

    @Override
    protected void onStart() {
        super.onStart();
        truckAnimation.start(findViewById(R.id.ivTruck));
    }

    @Override
    protected void onStop() {
        truckAnimation.stop(findViewById(R.id.ivTruck));
        super.onStop();
    }

    private void attemptLogin() {
        if (!btnLogin.isEnabled()) return;

        String username = text(etUsername).trim();
        String password = text(etPassword);

        if (username.isEmpty() || password.isEmpty()) {
            showError("Ingresa tu DNI y tu contraseña");
            return;
        }

        setLoading(true);

        apiClient.getService().login(new loginRequest(username, password))
                .enqueue(new Callback<loginResponse>() {
                    @Override
                    public void onResponse(Call<loginResponse> call, Response<loginResponse> response) {
                        setLoading(false);
                        if (response.isSuccessful() && response.body() != null) {
                            handleSuccess(response.body());
                        } else {
                            showError(parseError(response));
                        }
                    }

                    @Override
                    public void onFailure(Call<loginResponse> call, Throwable t) {
                        setLoading(false);
                        showError("No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.");
                    }
                });
    }

    private void handleSuccess(loginResponse body) {
        if (body.user == null) {
            showError("Respuesta inesperada del servidor");
            return;
        }
        // El servidor ya filtra por función; esta es una segunda verificación.
        String type = body.user.usertype != null ? body.user.usertype.slug : null;
        if (!sessionManager.DRIVER.equals(type) && !sessionManager.CITIZEN.equals(type)) {
            showError(NOT_ALLOWED);
            return;
        }
        session.saveSession(body.token, body.user);
        goToMain();
    }

    // Laravel responde 422 con: {"message": "...", "errors": {"username": ["..."]}}
    private String parseError(Response<?> response) {
        if (response.code() == 429) {
            return "Demasiados intentos. Espera un minuto e inténtalo de nuevo.";
        }
        try {
            if (response.errorBody() != null) {
                JsonObject json = JsonParser.parseString(response.errorBody().string()).getAsJsonObject();
                if (json.has("errors")) {
                    JsonObject errors = json.getAsJsonObject("errors");
                    String firstKey = errors.keySet().iterator().next();
                    return errors.getAsJsonArray(firstKey).get(0).getAsString();
                }
                if (json.has("message")) return json.get("message").getAsString();
            }
        } catch (Exception ignored) { }
        return "Error al iniciar sesión (" + response.code() + ")";
    }

    private void showForgotPassword() {
        // Igual que en el panel web: las cuentas las restablece el administrador.
        new MaterialAlertDialogBuilder(this)
                .setTitle("¿Olvidaste tu contraseña?")
                .setMessage("Comunícate con el Área de RSU para que restablezca tu contraseña.\n\n"
                        + "Ten a la mano tu DNI para que puedan identificarte.")
                .setPositiveButton("Entendido", null)
                .show();
    }

    private void showError(String msg) {
        tvError.setText(msg);
        tvError.setVisibility(View.VISIBLE);
    }

    private void setLoading(boolean loading) {
        btnLogin.setEnabled(!loading);
        btnLogin.setText(loading ? "" : "Ingresar");
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        etUsername.setEnabled(!loading);
        etPassword.setEnabled(!loading);
        if (loading) tvError.setVisibility(View.GONE);
    }

    private static String text(TextInputEditText et) {
        return et.getText() != null ? et.getText().toString() : "";
    }

    /** El conductor va a sus programaciones; el ciudadano, a las de su zona. */
    private void goToMain() {
        startActivity(new Intent(this, session.isCitizen() ? CitizenActivity.class : MainActivity.class));
        finish();
    }
}
