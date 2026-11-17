package com.example.rsu_app.model;

/** Zona para elegir en el registro o el perfil (GET /api/mobile/zones). */
public class zoneOption {
    public int id;
    public String name;
    public String district;
    /** Vértices del perímetro: [[lat, lng], ...]. Puede venir vacío. */
    public double[][] perimeter;
    public double[] center;
    /** Metros desde la ubicación del ciudadano (0 si está dentro), o null. */
    public Integer distance_meters;
    public boolean contains;
}
