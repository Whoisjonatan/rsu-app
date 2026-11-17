package com.example.rsu_app.model;

import java.util.List;

/** Recorrido del día con sus puntos GPS (GET /api/mobile/routes/{id}). */
public class trackingRoute {
    public int id;
    public int scheduling_id;
    public String code;
    public String date;
    /** programado, iniciado, bloqueado o finalizado. */
    public String status;
    public String status_label;
    public String zone;
    public String route;
    public scheduling.Vehicle vehicle;
    public List<String> helpers;
    public scheduling.Schedule schedule;
    /** "yyyy-MM-dd HH:mm:ss" (hora de Lima), o null. */
    public String started_at;
    public String finished_at;
    /** Segundos desde el inicio según el servidor: base del cronómetro. */
    public long elapsed_seconds;
    public String observation;
    public int interval_seconds;
    /** Metros mínimos entre dos puntos guardados. */
    public float min_distance;
    /** Metros recorridos (suma de los tramos entre puntos). */
    public double distance_meters;
    public List<pathPoint> paths;
}
