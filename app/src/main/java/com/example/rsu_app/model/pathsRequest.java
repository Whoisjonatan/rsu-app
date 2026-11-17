package com.example.rsu_app.model;

import java.util.List;

/** POST /api/mobile/routes/{id}/paths */
public class pathsRequest {
    public List<pathPoint> points;

    public pathsRequest(List<pathPoint> points) {
        this.points = points;
    }
}
