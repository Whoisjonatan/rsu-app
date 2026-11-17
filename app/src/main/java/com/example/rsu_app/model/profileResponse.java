package com.example.rsu_app.model;

/** GET/PUT /api/citizen/profile */
public class profileResponse {
    public user data;
    public Stats stats;

    public static class Stats {
        public int ratings;
        public String member_since;
    }
}
