package com.example.rsu_app.model;

/** Un recorrido del historial del conductor (GET /api/mobile/routes). */
public class historyRoute {
    public int id;
    public String code;
    /** yyyy-MM-dd */
    public String date;
    /** iniciado o finalizado. */
    public String status;
    public String status_label;
    public String zone;
    public scheduling.Vehicle vehicle;
    public scheduling.Schedule schedule;
    /** "yyyy-MM-dd HH:mm:ss" */
    public String started_at;
    public String finished_at;
    public long elapsed_seconds;
    public int points_count;
    public double distance_meters;
    public String observation;
}
