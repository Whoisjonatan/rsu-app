package com.example.rsu_app.model;

import java.util.List;

public class citizenHistoryResponse {
    public user.Zone zone;
    public List<citizenRoute> data;
    public int current_page;
    public int last_page;
    public int total;
}
