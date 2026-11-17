package com.example.rsu_app.model;

public class user {
    public int id;
    public String name;
    public String lastname;
    public String full_name;
    public String dni;
    public String email;
    public String phone;
    public String license;
    public String status;
    public userType usertype;
    /** Zona del ciudadano (o del personal), o null. */
    public Zone zone;

    public static class Zone {
        public int id;
        public String name;
    }
}
