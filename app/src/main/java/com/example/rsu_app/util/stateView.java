package com.example.rsu_app.util;

import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;

import com.example.rsu_app.R;

/** Rellena la tarjeta view_state.xml (vacío o error con "Reintentar"). */
public final class stateView {

    private stateView() {}

    public static void show(View state, @DrawableRes int icon, String title, String message, Runnable retry) {
        ((ImageView) state.findViewById(R.id.stateIcon)).setImageResource(icon);
        ((TextView) state.findViewById(R.id.stateTitle)).setText(title);
        ((TextView) state.findViewById(R.id.stateMessage)).setText(message);
        View btn = state.findViewById(R.id.btnRetry);
        btn.setVisibility(retry != null ? View.VISIBLE : View.GONE);
        if (retry != null) btn.setOnClickListener(v -> retry.run());
        state.setVisibility(View.VISIBLE);
    }

    public static void hide(View state) {
        state.setVisibility(View.GONE);
    }
}
