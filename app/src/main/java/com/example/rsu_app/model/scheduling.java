package com.example.rsu_app.model;

import java.util.List;

/** Una programación del conductor, como la devuelve GET /api/mobile/schedulings. */
public class scheduling {
    public int id;
    public String code;
    public String status;
    public String status_label;
    public String start_date;
    public String end_date;
    /** Fecha del recorrido que se muestra (yyyy-MM-dd). */
    public String date;
    public boolean is_today;
    public String date_label;
    public String weekdays_label;
    public String notes;
    public Schedule schedule;
    public String zone;
    public String route;
    public Vehicle vehicle;
    public List<String> helpers;
    /** Id del recorrido del día (vehicleroutes), o 0 si no hay. */
    public int vehicleroute_id;
    public String route_status;
    public String route_status_label;
    /** green, red, blue, amber o slate, como los badges del panel. */
    public String route_status_tone;
    public String block_reason;

    public static class Schedule {
        public String name;
        public String time_start;
        public String time_end;
    }

    public static class Vehicle {
        public String code;
        public String plate;
        public String name;
    }
}
