package com.example.rsu_app.model;

import java.util.List;

/** POST /api/mobile/routes/{id}/finish: observación y los puntos aún sin enviar. */
public class finishRequest {
    public String observation;
    public List<pathPoint> points;

    public finishRequest(String observation, List<pathPoint> points) {
        this.observation = observation;
        this.points = points;
    }
}
