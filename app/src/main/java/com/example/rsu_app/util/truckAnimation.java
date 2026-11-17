package com.example.rsu_app.util;

import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

/**
 * Arranca y detiene el camión animado (drawable/ic_truck_animated), que imita
 * el camión del panel web. Se detiene cuando la pantalla no está visible para
 * no gastar batería.
 */
public final class truckAnimation {

    private truckAnimation() { }

    public static void start(ImageView view) {
        Drawable d = view != null ? view.getDrawable() : null;
        if (d instanceof Animatable && !((Animatable) d).isRunning()) {
            ((Animatable) d).start();
        }
    }

    public static void stop(ImageView view) {
        Drawable d = view != null ? view.getDrawable() : null;
        if (d instanceof Animatable) {
            ((Animatable) d).stop();
        }
    }
}
