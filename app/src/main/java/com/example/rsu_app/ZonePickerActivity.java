package com.example.rsu_app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.ColorRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.location.LocationManagerCompat;
import androidx.core.os.CancellationSignal;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.rsu_app.api.apiClient;
import com.example.rsu_app.model.zoneOption;
import com.example.rsu_app.model.zonesResponse;
import com.example.rsu_app.util.maps;
import com.example.rsu_app.util.ui;
import com.google.android.material.button.MaterialButton;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polygon;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Elegir zona (registro y perfil del ciudadano). Muestra todas las zonas en
 * el mapa; con la ubicación del teléfono el servidor las ordena por cercanía
 * y se selecciona la más cercana (o la que contiene al ciudadano). Devuelve
 * EXTRA_ZONE_ID y EXTRA_ZONE_NAME.
 */
public class ZonePickerActivity extends AppCompatActivity {

    public static final String EXTRA_ZONE_ID = "zone_id";
    public static final String EXTRA_ZONE_NAME = "zone_name";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<Integer, Polygon> polygons = new HashMap<>();
    private List<zoneOption> zones = new ArrayList<>();
    private Integer nearestId;
    private int selectedId;
    private boolean located;
    /** El ciudadano ya tocó una zona: la ubicación no se la cambia. */
    private boolean userPicked;

    private MapView map;
    private Marker meMarker;
    private MaterialButton btnConfirm;
    private CancellationSignal locating;
    private Call<zonesResponse> pending;

    private final ActivityResultLauncher<String[]> permissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (hasPermission()) locate();
                else status("Sin acceso a tu ubicación: elige tu zona en el mapa o en la lista.", R.drawable.ic_alert, R.color.amber_50, R.color.amber_700);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this,
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        maps.init(this);
        setContentView(R.layout.activity_zone_picker);
        applyInsets();

        selectedId = getIntent().getIntExtra(EXTRA_ZONE_ID, 0);
        map = findViewById(R.id.map);
        maps.setup(map, false);
        btnConfirm = findViewById(R.id.btnConfirm);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnLocate).setOnClickListener(v -> {
            if (hasPermission()) locate();
            else askPermission();
        });
        btnConfirm.setOnClickListener(v -> confirm());

        loadZones(null);
        if (hasPermission()) locate();
        else askPermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        map.onResume();
    }

    @Override
    protected void onPause() {
        map.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (locating != null) locating.cancel();
        if (pending != null) pending.cancel();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- Ubicación

    private boolean hasPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void askPermission() {
        permissionLauncher.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION});
    }

    @SuppressWarnings("MissingPermission")
    private void locate() {
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm == null || !LocationManagerCompat.isLocationEnabled(lm)) {
            status("Tu ubicación está desactivada. Actívala y toca el botón de ubicación.", R.drawable.ic_alert, R.color.amber_50, R.color.amber_700);
            return;
        }
        status("Buscando tu ubicación…", R.drawable.ic_map_pin, R.color.stone_100, R.color.stone_600);

        // Una ubicación reciente sirve de inmediato; si no, se pide una nueva.
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            try {
                Location last = lm.getLastKnownLocation(provider);
                if (last != null && (SystemClock.elapsedRealtimeNanos() - last.getElapsedRealtimeNanos()) < 120_000_000_000L) {
                    onLocation(last);
                    return;
                }
            } catch (SecurityException | IllegalArgumentException ignored) {
            }
        }

        if (locating != null) locating.cancel();
        locating = new CancellationSignal();
        String provider = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER : LocationManager.NETWORK_PROVIDER;
        try {
            LocationManagerCompat.getCurrentLocation(lm, provider, locating, ContextCompat.getMainExecutor(this), location -> {
                if (location != null) onLocation(location);
                else status("No se pudo obtener tu ubicación. Elige tu zona en el mapa o en la lista.", R.drawable.ic_alert, R.color.amber_50, R.color.amber_700);
            });
        } catch (SecurityException e) {
            askPermission();
        }
        // Sin respuesta en 20 s: que el ciudadano elija a mano.
        final CancellationSignal signal = locating;
        handler.postDelayed(() -> {
            if (!located && signal == locating) {
                signal.cancel();
                status("No se pudo obtener tu ubicación. Elige tu zona en el mapa o en la lista.", R.drawable.ic_alert, R.color.amber_50, R.color.amber_700);
            }
        }, 20_000);
    }

    private void onLocation(Location location) {
        located = true;
        GeoPoint me = new GeoPoint(location.getLatitude(), location.getLongitude());
        if (meMarker == null) {
            meMarker = maps.marker(this, map, R.drawable.marker_current);
            map.getOverlays().add(meMarker);
        }
        meMarker.setPosition(me);
        map.invalidate();
        loadZones(location);
    }

    // ---------------------------------------------------------------- Zonas

    private void loadZones(Location location) {
        if (pending != null) pending.cancel();
        Double lat = location != null ? location.getLatitude() : null;
        Double lng = location != null ? location.getLongitude() : null;
        pending = apiClient.getService().zones(lat, lng);
        pending.enqueue(new Callback<zonesResponse>() {
            @Override
            public void onResponse(Call<zonesResponse> call, Response<zonesResponse> response) {
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    status("No se pudieron cargar las zonas (" + response.code() + ").", R.drawable.ic_alert, R.color.red_50, R.color.red_700);
                    return;
                }
                zones = response.body().data;
                nearestId = response.body().nearest_id;
                if (location != null && nearestId != null) {
                    // La más cercana queda elegida, salvo que ya haya otra elegida a mano.
                    if (!userPicked) selectedId = nearestId;
                    zoneOption nearest = find(nearestId);
                    if (nearest != null) {
                        if (nearest.contains) {
                            status("Estás dentro de la zona " + nearest.name + ".", R.drawable.ic_check_circle, R.color.green_50, R.color.green_700);
                        } else {
                            status("La zona más cercana es " + nearest.name
                                    + (nearest.distance_meters != null ? ", a " + ui.distance(nearest.distance_meters) : "") + ".",
                                    R.drawable.ic_map_pin, R.color.green_50, R.color.green_700);
                        }
                    }
                } else if (location != null) {
                    status("No hay zonas con perímetro cerca. Elige la tuya en la lista.", R.drawable.ic_alert, R.color.amber_50, R.color.amber_700);
                }
                render(location != null);
            }

            @Override
            public void onFailure(Call<zonesResponse> call, Throwable t) {
                if (call.isCanceled()) return;
                status("No se pudo conectar con el servidor.", R.drawable.ic_wifi_off, R.color.red_50, R.color.red_700);
            }
        });
    }

    private zoneOption find(Integer id) {
        if (id == null) return null;
        for (zoneOption z : zones) if (z.id == id) return z;
        return null;
    }

    private void render(boolean fitSelected) {
        // Polígonos
        for (Polygon p : polygons.values()) map.getOverlays().remove(p);
        polygons.clear();
        List<GeoPoint> all = new ArrayList<>();
        for (zoneOption z : zones) {
            if (z.perimeter == null || z.perimeter.length < 3) continue;
            Polygon polygon = maps.zone(this, map, z.perimeter, z.id == selectedId);
            polygon.setTitle(z.name);
            polygon.setOnClickListener((p, mapView, pos) -> {
                select(z.id, false);
                return true;
            });
            map.getOverlays().add(0, polygon);
            polygons.put(z.id, polygon);
            all.addAll(maps.points(z.perimeter));
        }
        if (meMarker != null) all.add(meMarker.getPosition());

        zoneOption selected = find(selectedId);
        if (fitSelected && selected != null && selected.perimeter != null && selected.perimeter.length >= 3) {
            List<GeoPoint> focus = maps.points(selected.perimeter);
            if (meMarker != null) focus.add(meMarker.getPosition());
            maps.fit(this, map, focus);
        } else {
            maps.fit(this, map, all);
        }

        renderList();
        updateButton();
        map.invalidate();
    }

    private void renderList() {
        LinearLayout list = findViewById(R.id.zoneList);
        list.removeAllViews();
        if (zones.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No hay zonas disponibles por ahora.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.stone_500));
            empty.setPadding(0, ui.dp(this, 12), 0, ui.dp(this, 12));
            list.addView(empty);
            return;
        }
        for (zoneOption z : zones) {
            View row = LayoutInflater.from(this).inflate(R.layout.item_zone_option, list, false);
            ((TextView) row.findViewById(R.id.tvName)).setText(z.name);
            List<String> info = new ArrayList<>();
            if (!ui.isBlank(z.district)) info.add(z.district);
            if (z.contains) info.add("estás aquí");
            else if (z.distance_meters != null) info.add("a " + ui.distance(z.distance_meters));
            if (z.perimeter == null || z.perimeter.length < 3) info.add("sin perímetro en el mapa");
            ((TextView) row.findViewById(R.id.tvInfo)).setText(android.text.TextUtils.join(" · ", info));
            row.findViewById(R.id.tvBadge).setVisibility(nearestId != null && nearestId == z.id ? View.VISIBLE : View.GONE);
            row.findViewById(R.id.ivCheck).setVisibility(z.id == selectedId ? View.VISIBLE : View.INVISIBLE);
            row.setOnClickListener(v -> select(z.id, true));
            list.addView(row);
        }
    }

    private void select(int id, boolean focus) {
        selectedId = id;
        userPicked = true;
        for (Map.Entry<Integer, Polygon> e : polygons.entrySet()) maps.styleZone(this, e.getValue(), e.getKey() == id);
        zoneOption z = find(id);
        if (focus && z != null && z.perimeter != null && z.perimeter.length >= 3) maps.fit(this, map, maps.points(z.perimeter));
        renderList();
        updateButton();
        map.invalidate();
    }

    private void updateButton() {
        zoneOption z = find(selectedId);
        btnConfirm.setEnabled(z != null);
        btnConfirm.setText(z != null ? "Usar la zona " + z.name : "Elige una zona");
    }

    private void confirm() {
        zoneOption z = find(selectedId);
        if (z == null) return;
        Intent data = new Intent().putExtra(EXTRA_ZONE_ID, z.id).putExtra(EXTRA_ZONE_NAME, z.name);
        setResult(RESULT_OK, data);
        finish();
    }

    // ---------------------------------------------------------------- Utilidades

    private void status(String text, int icon, @ColorRes int bg, @ColorRes int fg) {
        TextView tv = findViewById(R.id.tvStatus);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, fg));
        ImageView iv = findViewById(R.id.ivStatus);
        iv.setImageResource(icon);
        iv.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, fg)));
        findViewById(R.id.statusStrip).setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, bg)));
    }

    private void applyInsets() {
        View header = findViewById(R.id.header);
        View bar = findViewById(R.id.bottomBar);
        View root = findViewById(R.id.root);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) header.getLayoutParams();
        int top = lp.topMargin;
        int barBottom = bar.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, 0, bars.right, 0);
            lp.topMargin = top + bars.top;
            header.setLayoutParams(lp);
            bar.setPadding(bar.getPaddingLeft(), bar.getPaddingTop(), bar.getPaddingRight(), barBottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
