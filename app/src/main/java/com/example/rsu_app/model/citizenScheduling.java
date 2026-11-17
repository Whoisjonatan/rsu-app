package com.example.rsu_app.model;

/** Programación de la zona del ciudadano (GET /api/citizen/schedulings). */
public class citizenScheduling {
    public int id;
    public String code;
    public String date;
    public boolean is_today;
    public scheduling.Schedule schedule;
    public scheduling.Vehicle vehicle;
    /** Recorrido del día, o null si aún no existe. */
    public Integer vehicleroute_id;
    public String route_status;
    public String route_status_label;
    public String route_status_tone;
    /** "HH:mm" o null. */
    public String started_at;
    public String finished_at;

    // Solo en el detalle (GET /api/citizen/schedulings/{id}).
    public String route_name;
    public String district;
    public double[][] zone_perimeter;
    public rating my_rating;
}
