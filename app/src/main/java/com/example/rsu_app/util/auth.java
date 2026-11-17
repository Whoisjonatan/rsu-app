package com.example.rsu_app.util;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

import com.example.rsu_app.loginActivity;

/** Sesión vencida o sin permiso: vuelve al login limpiando la pila. */
public final class auth {

    private auth() {}

    public static void expired(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        Toast.makeText(activity, "Tu sesión expiró. Vuelve a ingresar.", Toast.LENGTH_LONG).show();
        new sessionManager(activity).clear();
        Intent intent = new Intent(activity, loginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity.startActivity(intent);
        activity.finish();
    }

    public static String bearer(android.content.Context ctx) {
        return "Bearer " + new sessionManager(ctx).getToken();
    }
}
