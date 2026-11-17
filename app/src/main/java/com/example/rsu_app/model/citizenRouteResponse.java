package com.example.rsu_app.model;

import java.util.List;

public class citizenRouteResponse {
    public citizenRoute data;
    /** Puntos nuevos (después de after_id). */
    public List<Point> points;

    public static class Point {
        public int id;
        public double latitude;
        public double longitude;
    }
}
