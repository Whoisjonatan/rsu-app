package com.example.rsu_app.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.rsu_app.model.user;

public class sessionManager {

    /** Slug de la función Conductor en la tabla usertypes (UserType::DRIVER). */
    public static final String DRIVER = "conductor";

    /** Slug del tipo Ciudadano (UserType::CITIZEN): ciudadanos registrados desde la app. */
    public static final String CITIZEN = "ciudadano";

    private static final String PREFS = "rsu_session";
    private final SharedPreferences prefs;

    public sessionManager(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public void saveSession(String token, user u) {
        prefs.edit().putString("token", token).apply();
        saveUser(u);
    }

    /** Actualiza los datos guardados del usuario (tras editar el perfil). */
    public void saveUser(user u) {
        prefs.edit()
                .putInt("user_id", u.id)
                .putString("name", u.name)
                .putString("lastname", u.lastname)
                .putString("full_name", u.full_name)
                .putString("dni", u.dni)
                .putString("email", u.email)
                .putString("phone", u.phone)
                .putString("license", u.license)
                .putString("user_type", u.usertype != null ? u.usertype.slug : "")
                .putString("user_type_name", u.usertype != null ? u.usertype.name : "")
                .putInt("zone_id", u.zone != null ? u.zone.id : 0)
                .putString("zone_name", u.zone != null ? u.zone.name : null)
                .apply();
    }

    public String getToken() { return prefs.getString("token", null); }
    public int getUserId() { return prefs.getInt("user_id", 0); }
    public String getName() { return prefs.getString("name", ""); }
    public String getLastname() { return prefs.getString("lastname", ""); }
    public String getFullName() { return prefs.getString("full_name", ""); }
    public String getDni() { return prefs.getString("dni", null); }
    public String getEmail() { return prefs.getString("email", null); }
    public String getPhone() { return prefs.getString("phone", null); }
    public String getLicense() { return prefs.getString("license", null); }
    public String getUserType() { return prefs.getString("user_type", ""); }
    public String getUserTypeName() { return prefs.getString("user_type_name", ""); }

    public boolean isLoggedIn() { return getToken() != null; }

    public boolean isDriver() { return DRIVER.equals(getUserType()); }

    public boolean isCitizen() { return CITIZEN.equals(getUserType()); }

    public int getZoneId() { return prefs.getInt("zone_id", 0); }
    public String getZoneName() { return prefs.getString("zone_name", null); }

    public void clear() { prefs.edit().clear().apply(); }
}
