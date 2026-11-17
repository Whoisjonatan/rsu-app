package com.example.rsu_app.model;

import java.util.List;

public class zonesResponse {
    public List<zoneOption> data;
    /** La más cercana a la ubicación enviada, o null. */
    public Integer nearest_id;
}
