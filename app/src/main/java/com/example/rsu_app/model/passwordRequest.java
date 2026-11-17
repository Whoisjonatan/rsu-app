package com.example.rsu_app.model;

public class passwordRequest {
    public String current_password, password;

    public passwordRequest(String current, String password) {
        this.current_password = current;
        this.password = password;
    }
}
