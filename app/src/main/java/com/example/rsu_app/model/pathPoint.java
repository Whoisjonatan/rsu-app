package com.example.rsu_app.model;

/** Un punto GPS del recorrido. recorded_at solo se envía (hora del teléfono). */
public class pathPoint {
    public double latitude;
    public double longitude;
    public String recorded_at;

    public pathPoint() {}

    public pathPoint(double latitude, double longitude, String recordedAt) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.recorded_at = recordedAt;
    }
}
