package com.example.rsu_app.util;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.rsu_app.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Diálogo de confirmación con icono en círculo y botones apilados (dialog_confirm.xml). */
public final class dialogs {

    private dialogs() {}

    /**
     * @param negative texto del botón secundario, o null para mostrar solo el principal.
     * @param onPositive se ejecuta al tocar el botón principal (el diálogo ya se cerró).
     */
    public static AlertDialog confirm(Activity activity, @DrawableRes int icon, @ColorRes int circle,
                                      String title, String message, String positive, String negative,
                                      Runnable onPositive) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_confirm, null, false);
        ((ImageView) view.findViewById(R.id.icon)).setImageResource(icon);
        view.findViewById(R.id.iconBox).setBackgroundTintList(
                ColorStateList.valueOf(ContextCompat.getColor(activity, circle)));
        ((TextView) view.findViewById(R.id.title)).setText(title);
        ((TextView) view.findViewById(R.id.message)).setText(message);

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(view)
                .setCancelable(negative != null)
                .create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        TextView btnPositive = view.findViewById(R.id.btnPositive);
        btnPositive.setText(positive);
        btnPositive.setOnClickListener(v -> {
            dialog.dismiss();
            if (onPositive != null) onPositive.run();
        });

        TextView btnNegative = view.findViewById(R.id.btnNegative);
        if (negative == null) {
            btnNegative.setVisibility(View.GONE);
        } else {
            btnNegative.setText(negative);
            btnNegative.setOnClickListener(v -> dialog.dismiss());
        }

        dialog.show();
        return dialog;
    }
}
