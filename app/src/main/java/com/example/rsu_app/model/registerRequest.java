package com.example.rsu_app.model;

/** POST /api/mobile/register: alta de un ciudadano desde la app. */
public class registerRequest {
    public String dni, name, lastname, email, password;
    public int zone_id;

    public registerRequest(String dni, String name, String lastname, String email, String password, int zoneId) {
        this.dni = dni;
        this.name = name;
        this.lastname = lastname;
        this.email = email;
        this.password = password;
        this.zone_id = zoneId;
    }
}
