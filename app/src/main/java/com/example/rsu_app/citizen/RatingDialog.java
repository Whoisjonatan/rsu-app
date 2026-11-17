package com.example.rsu_app.citizen;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.RatingBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.rsu_app.R;
import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.citizenRoute;
import com.example.rsu_app.model.citizenRouteResponse;
import com.example.rsu_app.model.rating;
import com.example.rsu_app.model.ratingRequest;
import com.example.rsu_app.util.apiErrors;
import com.example.rsu_app.util.auth;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.util.function.Consumer;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** Diálogo para calificar (o corregir la calificación de) un recorrido finalizado. */
public final class RatingDialog {

    private static final String[] LABELS = {"Toca las estrellas", "Muy malo", "Malo", "Regular", "Bueno", "Excelente"};

    private RatingDialog() {}

    public static void show(Activity activity, int routeId, rating current, Consumer<citizenRoute> onSaved) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_rating, null, false);
        RatingBar bar = view.findViewById(R.id.ratingBar);
        TextView label = view.findViewById(R.id.tvStarsLabel);
        TextInputEditText comment = view.findViewById(R.id.etComment);
        TextView error = view.findViewById(R.id.tvError);
        MaterialButton send = view.findViewById(R.id.btnSend);

        if (current != null) {
            bar.setRating(current.stars);
            label.setText(LABELS[current.stars]);
            if (current.comment != null) comment.setText(current.comment);
            send.setEnabled(true);
            send.setText("Actualizar calificación");
        }
        bar.setOnRatingBarChangeListener((rb, value, fromUser) -> {
            int stars = Math.max(0, Math.min(5, Math.round(value)));
            label.setText(LABELS[stars]);
            send.setEnabled(stars > 0);
        });

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity).setView(view).create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        view.findViewById(R.id.btnCancel).setOnClickListener(v -> dialog.dismiss());

        send.setOnClickListener(v -> {
            int stars = Math.round(bar.getRating());
            if (stars < 1) return;
            String text = comment.getText() != null ? comment.getText().toString().trim() : "";
            send.setEnabled(false);
            send.setText("Enviando…");
            error.setVisibility(View.GONE);

            apiClient.getService().rateRoute(auth.bearer(activity), routeId, new ratingRequest(stars, text.isEmpty() ? null : text))
                    .enqueue(new Callback<citizenRouteResponse>() {
                        @Override
                        public void onResponse(Call<citizenRouteResponse> call, Response<citizenRouteResponse> response) {
                            if (response.code() == 401 || response.code() == 403) {
                                dialog.dismiss();
                                auth.expired(activity);
                                return;
                            }
                            if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                                dialog.dismiss();
                                Toast.makeText(activity, "¡Gracias por tu calificación!", Toast.LENGTH_SHORT).show();
                                if (onSaved != null) onSaved.accept(response.body().data);
                                return;
                            }
                            String field = apiErrors.field(response, "comment");
                            if (field == null) field = apiErrors.field(response, "stars");
                            error.setText(field != null ? field : apiErrors.message(response, "No se pudo guardar la calificación."));
                            error.setVisibility(View.VISIBLE);
                            send.setEnabled(true);
                            send.setText(current != null ? "Actualizar calificación" : "Enviar calificación");
                        }

                        @Override
                        public void onFailure(Call<citizenRouteResponse> call, Throwable t) {
                            error.setText("No se pudo conectar con el servidor.");
                            error.setVisibility(View.VISIBLE);
                            send.setEnabled(true);
                            send.setText(current != null ? "Actualizar calificación" : "Enviar calificación");
                        }
                    });
        });

        dialog.show();
    }
}
