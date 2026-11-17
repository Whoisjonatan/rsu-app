package com.example.rsu_app.util;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.core.content.ContextCompat;

import com.example.rsu_app.R;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Utilidades de presentación compartidas por las pantallas de la app. */
public final class ui {

    public static final Locale PERU = Locale.forLanguageTag("es-PE");

    private ui() { }

    public static int dp(Context ctx, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                ctx.getResources().getDisplayMetrics()));
    }

    /** Badge con los tonos del panel web (green, red, blue, amber, slate). */
    public static void styleBadge(Context ctx, TextView badge, String tone) {
        @ColorRes int bg, fg;
        switch (tone != null ? tone : "slate") {
            case "green": bg = R.color.brand_50; fg = R.color.brand_700; break;
            case "red":   bg = R.color.red_50;   fg = R.color.red_700;   break;
            case "blue":  bg = R.color.blue_50;  fg = R.color.blue_700;  break;
            case "amber": bg = R.color.amber_50; fg = R.color.amber_700; break;
            // En curso (programación iniciada): verde sólido, como en el panel.
            case "live":  bg = R.color.brand_600; fg = R.color.white;    break;
            default:      bg = R.color.stone_100; fg = R.color.stone_600;
        }
        GradientDrawable d = new GradientDrawable();
        d.setColor(ContextCompat.getColor(ctx, bg));
        d.setCornerRadius(dp(ctx, 999));
        badge.setBackground(d);
        badge.setTextColor(ContextCompat.getColor(ctx, fg));
    }

    /** "yyyy-MM-dd" → Date, o null. */
    public static Date parseDate(String value) {
        if (value == null) return null;
        try {
            return new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(value);
        } catch (ParseException e) {
            return null;
        }
    }

    /** "jueves, 6 de noviembre de 2026". */
    public static String longDate(Date date) {
        return new SimpleDateFormat("EEEE, d 'de' MMMM 'de' yyyy", PERU).format(date);
    }

    /** "jue." → "JUE", "nov." → "NOV". */
    public static String shortName(String pattern, Date date) {
        return new SimpleDateFormat(pattern, PERU).format(date).replace(".", "").toUpperCase(PERU);
    }

    public static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase(PERU) + s.substring(1);
    }

    /** "Ruiz, Ana" (formato full_name del sistema) → "Ana Ruiz". */
    public static String prettyName(String fullName) {
        if (fullName == null) return "";
        String[] parts = fullName.split(",\\s*", 2);
        return parts.length == 2 ? parts[1] + " " + parts[0] : fullName;
    }

    public static String joinNames(List<String> names) {
        StringBuilder sb = new StringBuilder();
        for (String n : names) {
            if (n == null) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(prettyName(n));
        }
        return sb.toString();
    }

    /** Iniciales para el avatar: "Ana Ruiz" → "AR". */
    public static String initials(String name) {
        StringBuilder sb = new StringBuilder();
        for (String part : name.trim().split("\\s+")) {
            if (!part.isEmpty() && sb.length() < 2) sb.append(Character.toUpperCase(part.charAt(0)));
        }
        return sb.toString();
    }

    public static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** Duración legible: "1 h 25 min", "12 min", "45 s". */
    public static String duration(long seconds) {
        if (seconds < 60) return seconds + " s";
        long h = seconds / 3600, m = (seconds % 3600) / 60;
        return h > 0 ? h + " h " + m + " min" : m + " min";
    }

    /** Distancia legible: "350 m", "2.35 km". */
    public static String distance(double meters) {
        return meters < 1000
                ? String.format(Locale.US, "%.0f m", meters)
                : String.format(Locale.US, "%.2f km", meters / 1000);
    }

    /** 4 → "★★★★☆". */
    public static String stars(int stars) {
        int n = Math.max(0, Math.min(5, stars));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) sb.append(i < n ? '★' : '☆');
        return sb.toString();
    }

    /** "2026-11-16 16:50:12" → "16:50", o null. */
    public static String hourOf(String dateTime) {
        return dateTime != null && dateTime.length() >= 16 ? dateTime.substring(11, 16) : null;
    }
}
