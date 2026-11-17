package com.example.rsu_app;

import android.graphics.Color;
import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.example.rsu_app.citizen.CitizenHistoryFragment;
import com.example.rsu_app.citizen.CitizenProfileFragment;
import com.example.rsu_app.citizen.CitizenSchedulingsFragment;
import com.example.rsu_app.util.dialogs;
import com.example.rsu_app.util.sessionManager;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * App del ciudadano: Programaciones de su zona, Mis recorridos (historial con
 * su calificación) y Perfil. Las pestañas se conservan al cambiar entre ellas.
 */
public class CitizenActivity extends AppCompatActivity {

    public static final String EXTRA_WELCOME = "welcome";

    private static final String[] TAGS = {"schedulings", "history", "profile"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);

        sessionManager session = new sessionManager(this);
        if (!session.isLoggedIn() || !session.isCitizen()) {
            finish();
            return;
        }

        setContentView(R.layout.activity_citizen);
        applyInsets();

        BottomNavigationView nav = findViewById(R.id.bottomNav);
        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            show(id == R.id.nav_history ? 1 : id == R.id.nav_profile ? 2 : 0);
            return true;
        });
        // Volver a tocar la pestaña activa recarga su contenido.
        nav.setOnItemReselectedListener(item -> {
            Fragment f = getSupportFragmentManager().findFragmentByTag(
                    TAGS[item.getItemId() == R.id.nav_history ? 1 : item.getItemId() == R.id.nav_profile ? 2 : 0]);
            if (f instanceof Reloadable) ((Reloadable) f).reload();
        });

        if (savedInstanceState == null) {
            show(0);
            if (getIntent().getBooleanExtra(EXTRA_WELCOME, false)) {
                dialogs.confirm(this, R.drawable.ic_check, R.color.green_600,
                        "¡Bienvenido, " + session.getName() + "!",
                        "Tu cuenta quedó creada. Aquí verás cuándo pasa el camión por la zona "
                                + session.getZoneName() + " y podrás seguirlo en el mapa.",
                        "Empezar", null, null);
            }
        }
    }

    /** Las pestañas que se pueden recargar al volver a tocarlas. */
    public interface Reloadable {
        void reload();
    }

    private void show(int index) {
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction();
        for (int i = 0; i < TAGS.length; i++) {
            Fragment f = fm.findFragmentByTag(TAGS[i]);
            if (i == index) {
                if (f == null) tx.add(R.id.container, create(i), TAGS[i]);
                else tx.show(f);
            } else if (f != null) {
                tx.hide(f);
            }
        }
        tx.commit();
    }

    private Fragment create(int index) {
        switch (index) {
            case 1: return new CitizenHistoryFragment();
            case 2: return new CitizenProfileFragment();
            default: return new CitizenSchedulingsFragment();
        }
    }

    /** Tras cambiar de zona en el perfil, las otras pestañas se recargan. */
    public void zoneChanged() {
        for (int i = 0; i < 2; i++) {
            Fragment f = getSupportFragmentManager().findFragmentByTag(TAGS[i]);
            if (f instanceof Reloadable) ((Reloadable) f).reload();
        }
    }

    private void applyInsets() {
        // La navegación inferior ya se acomoda sola a la barra del sistema; cada
        // pestaña usa solo el margen superior para su cabecera.
        View root = findViewById(R.id.root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, 0);
            return insets;
        });
    }
}
