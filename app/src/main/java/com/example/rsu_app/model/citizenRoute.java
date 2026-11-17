package com.example.rsu_app.model;

/** Recorrido visto por el ciudadano: estado, indicadores y calificaciones. */
public class citizenRoute {
    public int id;
    public int scheduling_id;
    public String code;
    public String date;
    /** iniciado o finalizado. */
    public String status;
    public String status_label;
    public scheduling.Vehicle vehicle;
    public scheduling.Schedule schedule;
    /** "yyyy-MM-dd HH:mm:ss" */
    public String started_at;
    public String finished_at;
    public long elapsed_seconds;
    public int points_count;
    public double distance_meters;
    public boolean can_rate;
    public rating my_rating;
    public Double rating_average;
    public int rating_count;

    // Solo en GET /api/citizen/routes/{id}.
    public Last last;
    public Integer seconds_since_last;
    public double[][] zone_perimeter;

    public static class Last {
        public double lat;
        public double lng;
        public String at;
    }
}
