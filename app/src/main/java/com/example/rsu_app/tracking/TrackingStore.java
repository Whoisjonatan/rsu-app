package com.example.rsu_app.tracking;

import android.location.Location;

import com.example.rsu_app.model.pathPoint;

import java.util.ArrayList;
import java.util.List;

/**
 * Estado en memoria del recorrido en curso, compartido entre el servicio que
 * registra la ubicación y la pantalla que la muestra. Todo se usa desde el
 * hilo principal (los callbacks de ubicación y de Retrofit llegan ahí).
 */
public final class TrackingStore {

    /** Lo que muestra la franja de estado de la pantalla. */
    public enum State {
        /** Esperando la primera ubicación del GPS. */
        WAITING_FIX,
        /** Guardó un punto nuevo en el último ciclo. */
        RECORDING,
        /** La ubicación no cambió (semáforo, descarga): no se guardó. */
        STILL,
        /** El GPS da una ubicación muy imprecisa: no se guardó. */
        WEAK_SIGNAL,
        /** La ubicación del teléfono está desactivada. */
        GPS_OFF,
        /** El recorrido se cerró (o el servidor ya no lo acepta). */
        ENDED
    }

    public interface Listener {
        void onTrackingChanged();
    }

    private static final TrackingStore INSTANCE = new TrackingStore();

    public static TrackingStore get() {
        return INSTANCE;
    }

    private int routeId;
    /** Todos los puntos aceptados del recorrido (los del servidor + los nuevos). */
    private final List<double[]> points = new ArrayList<>();
    /** Puntos aceptados que aún no llegaron al servidor. */
    private final List<pathPoint> pending = new ArrayList<>();
    private Location current;
    private State state = State.WAITING_FIX;
    private boolean offline;
    private String endedMessage;
    private float minDistance = 10f;
    private final List<Listener> listeners = new ArrayList<>();

    private TrackingStore() {}

    // ---------------------------------------------------------------- Lectura

    public int getRouteId() { return routeId; }
    public List<double[]> getPoints() { return points; }
    public List<pathPoint> getPending() { return pending; }
    public Location getCurrent() { return current; }
    public State getState() { return state; }
    public boolean isOffline() { return offline; }
    public String getEndedMessage() { return endedMessage; }
    public float getMinDistance() { return minDistance; }

    public double[] lastPoint() {
        return points.isEmpty() ? null : points.get(points.size() - 1);
    }

    // ---------------------------------------------------------------- Escritura

    /**
     * Carga los puntos que ya tiene el servidor y les suma los locales que aún
     * no se enviaron (si el servicio siguió corriendo para este recorrido).
     */
    public void seed(int routeId, List<pathPoint> serverPoints, float minDistance) {
        if (minDistance > 0) this.minDistance = minDistance;
        if (this.routeId != routeId) reset(routeId);

        points.clear();
        if (serverPoints != null) {
            for (pathPoint p : serverPoints) points.add(new double[]{p.latitude, p.longitude});
        }
        for (pathPoint p : pending) points.add(new double[]{p.latitude, p.longitude});
        notifyListeners();
    }

    public void reset(int routeId) {
        this.routeId = routeId;
        points.clear();
        pending.clear();
        current = null;
        state = State.WAITING_FIX;
        offline = false;
        endedMessage = null;
    }

    void setCurrent(Location location) {
        current = location;
        notifyListeners();
    }

    void accept(pathPoint point) {
        points.add(new double[]{point.latitude, point.longitude});
        pending.add(point);
        state = State.RECORDING;
        notifyListeners();
    }

    void setState(State newState) {
        if (state == State.ENDED) return;
        state = newState;
        notifyListeners();
    }

    void sent(int count) {
        pending.subList(0, Math.min(count, pending.size())).clear();
        offline = false;
        notifyListeners();
    }

    void setOffline(boolean value) {
        offline = value;
        notifyListeners();
    }

    void end(String message) {
        state = State.ENDED;
        endedMessage = message;
        notifyListeners();
    }

    // ---------------------------------------------------------------- Oyentes

    public void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyListeners() {
        for (Listener l : new ArrayList<>(listeners)) l.onTrackingChanged();
    }
}
