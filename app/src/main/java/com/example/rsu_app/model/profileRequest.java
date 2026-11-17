package com.example.rsu_app.model;

public class profileRequest {
    public String name, lastname, email, phone;
    public int zone_id;

    public profileRequest(String name, String lastname, String email, String phone, int zoneId) {
        this.name = name;
        this.lastname = lastname;
        this.email = email;
        this.phone = phone;
        this.zone_id = zoneId;
    }
}
