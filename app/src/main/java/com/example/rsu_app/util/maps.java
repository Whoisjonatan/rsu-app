package com.example.rsu_app.util;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Paint;
import android.view.MotionEvent;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.example.rsu_app.R;

import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.util.BoundingBox;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.CustomZoomButtonsController;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polygon;
import org.osmdroid.views.overlay.Polyline;

import java.util.ArrayList;
import java.util.List;

/** Mapas de OpenStreetMap (osmdroid) con el estilo de la app. */
public final class maps {

    /** Chiclayo: centro por defecto. */
    public static final GeoPoint DEFAULT_CENTER = new GeoPoint(-6.7714, -79.8409);

    private maps() {}

    /**
     * Nombre con el que la app se identifica ante los servidores de mapas de
     * OpenStreetMap. Su política exige uno propio y descriptivo: con el nombre
     * de paquete (com.example.rsu_app) devuelven 403 "Access blocked".
     */
    private static final String USER_AGENT = "RSU-Reciclaje-USAT/1.0 (Android)";

    /**
     * Mapa estándar de OpenStreetMap. Es lo mismo que TileSourceFactory.MAPNIK,
     * pero con el servidor actual (sin los subdominios a/b/c, en desuso) y con
     * otro nombre: osmdroid guarda la caché por nombre de fuente, así no vuelve
     * a mostrar los mosaicos "Access blocked" que quedaron guardados.
     */
    public static final XYTileSource OSM = new XYTileSource(
            "OSM-RSU", 0, 19, 256, ".png",
            new String[] {"https://tile.openstreetmap.org/"},
            "© OpenStreetMap contributors");

    /** Identificarse ante OpenStreetMap; llamar antes de setContentView. */
    public static void init(Context ctx) {
        Configuration.getInstance().load(ctx, ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE));
        Configuration.getInstance().setUserAgentValue(USER_AGENT);
    }

    /**
     * Configuración común. Con insideScroll, tocar el mapa no hace scroll de
     * la pantalla que lo contiene.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void setup(MapView map, boolean insideScroll) {
        map.setTileSource(OSM);
        map.setMultiTouchControls(true);
        map.setTilesScaledToDpi(true);
        map.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.NEVER);
        map.setMinZoomLevel(5.0);
        map.setMaxZoomLevel(19.0);
        map.getController().setZoom(13.0);
        map.getController().setCenter(DEFAULT_CENTER);
        if (insideScroll) {
            map.setOnTouchListener((v, event) -> {
                int action = event.getActionMasked();
                v.getParent().requestDisallowInterceptTouchEvent(
                        action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL);
                return false;
            });
        }
    }

    public static List<GeoPoint> points(double[][] perimeter) {
        List<GeoPoint> list = new ArrayList<>();
        if (perimeter != null) {
            for (double[] p : perimeter) {
                if (p != null && p.length >= 2) list.add(new GeoPoint(p[0], p[1]));
            }
        }
        return list;
    }

    /** Perímetro de una zona: verde con relleno suave; resaltado más intenso. */
    public static Polygon zone(Context ctx, MapView map, double[][] perimeter, boolean highlighted) {
        Polygon polygon = new Polygon(map);
        polygon.setPoints(points(perimeter));
        styleZone(ctx, polygon, highlighted);
        polygon.setInfoWindow(null);
        return polygon;
    }

    public static void styleZone(Context ctx, Polygon polygon, boolean highlighted) {
        int color = ContextCompat.getColor(ctx, highlighted ? R.color.brand_500 : R.color.stone_500);
        polygon.getFillPaint().setColor(ColorUtils.setAlphaComponent(color, highlighted ? 60 : 25));
        Paint outline = polygon.getOutlinePaint();
        outline.setColor(color);
        outline.setStrokeWidth(ui.dp(ctx, highlighted ? 3 : 1.5f));
        outline.setAntiAlias(true);
    }

    /** Línea del trayecto del camión. */
    public static Polyline path(Context ctx, MapView map) {
        Polyline line = new Polyline(map);
        Paint paint = line.getOutlinePaint();
        paint.setColor(ContextCompat.getColor(ctx, R.color.brand_600));
        paint.setStrokeWidth(ui.dp(ctx, 5));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setAntiAlias(true);
        line.setOnClickListener((polyline, mapView, eventPos) -> true);
        return line;
    }

    public static Marker marker(Context ctx, MapView map, int drawable) {
        Marker m = new Marker(map);
        m.setIcon(ContextCompat.getDrawable(ctx, drawable));
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
        m.setInfoWindow(null);
        m.setOnMarkerClickListener((mk, mv) -> true);
        return m;
    }

    /** Encuadra los puntos cuando el mapa ya tiene tamaño. */
    public static void fit(Context ctx, MapView map, List<GeoPoint> points) {
        if (points.isEmpty()) return;
        if (points.size() == 1) {
            map.getController().setZoom(16.0);
            map.getController().setCenter(points.get(0));
            return;
        }
        BoundingBox box = BoundingBox.fromGeoPointsSafe(points).increaseByScale(1.25f);
        map.post(() -> map.zoomToBoundingBox(box, false, ui.dp(ctx, 24)));
    }
}
