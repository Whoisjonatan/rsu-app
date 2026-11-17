package com.example.rsu_app.api;

import com.example.rsu_app.model.citizenHistoryResponse;
import com.example.rsu_app.model.citizenRouteResponse;
import com.example.rsu_app.model.citizenSchedulingResponse;
import com.example.rsu_app.model.citizenSchedulingsResponse;
import com.example.rsu_app.model.finishRequest;
import com.example.rsu_app.model.historyResponse;
import com.example.rsu_app.model.loginRequest;
import com.example.rsu_app.model.loginResponse;
import com.example.rsu_app.model.messageResponse;
import com.example.rsu_app.model.passwordRequest;
import com.example.rsu_app.model.pathsRequest;
import com.example.rsu_app.model.pathsResponse;
import com.example.rsu_app.model.profileRequest;
import com.example.rsu_app.model.profileResponse;
import com.example.rsu_app.model.ratingRequest;
import com.example.rsu_app.model.registerRequest;
import com.example.rsu_app.model.schedulingDetailResponse;
import com.example.rsu_app.model.schedulingsResponse;
import com.example.rsu_app.model.trackingResponse;
import com.example.rsu_app.model.zonesResponse;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface apiService {

    // Login de la app con DNI y clave: conductores y ciudadanos.
    @POST("mobile/login")
    Call<loginResponse> login(@Body loginRequest request);

    // ---- Ciudadano ----

    // Registro de ciudadanos (devuelve token y usuario, como el login).
    @POST("mobile/register")
    Call<loginResponse> register(@Body registerRequest request);

    // Zonas activas; con lat/lng vienen ordenadas por cercanía (lat/lng pueden ir null).
    @GET("mobile/zones")
    Call<zonesResponse> zones(@Query("lat") Double lat, @Query("lng") Double lng);

    @GET("citizen/schedulings")
    Call<citizenSchedulingsResponse> citizenSchedulings(@Header("Authorization") String bearer);

    @GET("citizen/schedulings/{id}")
    Call<citizenSchedulingResponse> citizenScheduling(@Header("Authorization") String bearer, @Path("id") int id);

    // Recorrido de su zona; con after_id solo los puntos nuevos.
    @GET("citizen/routes/{id}")
    Call<citizenRouteResponse> citizenRoute(@Header("Authorization") String bearer, @Path("id") int id, @Query("after_id") int afterId);

    @POST("citizen/routes/{id}/rating")
    Call<citizenRouteResponse> rateRoute(@Header("Authorization") String bearer, @Path("id") int id, @Body ratingRequest body);

    @GET("citizen/routes")
    Call<citizenHistoryResponse> citizenHistory(@Header("Authorization") String bearer, @Query("page") int page);

    @GET("citizen/profile")
    Call<profileResponse> profile(@Header("Authorization") String bearer);

    @PUT("citizen/profile")
    Call<profileResponse> updateProfile(@Header("Authorization") String bearer, @Body profileRequest body);

    @PUT("citizen/password")
    Call<messageResponse> updatePassword(@Header("Authorization") String bearer, @Body passwordRequest body);

    // ---- Conductor ----

    // Programaciones del conductor autenticado, de hoy en adelante.
    @GET("mobile/schedulings")
    Call<schedulingsResponse> mySchedulings(@Header("Authorization") String bearer);

    // Detalle de una programación con la asistencia de la tripulación.
    @GET("mobile/schedulings/{id}")
    Call<schedulingDetailResponse> schedulingDetail(@Header("Authorization") String bearer, @Path("id") int id);

    // Historial de recorridos del conductor (15 por página).
    @GET("mobile/routes")
    Call<historyResponse> history(@Header("Authorization") String bearer, @Query("page") int page);

    // ---- Recorrido en curso (id = vehicleroute_id) ----

    // Datos del recorrido y los puntos ya registrados.
    @GET("mobile/routes/{id}")
    Call<trackingResponse> route(@Header("Authorization") String bearer, @Path("id") int id);

    // Inicia el recorrido (todo el personal debe haber marcado asistencia).
    @POST("mobile/routes/{id}/start")
    Call<trackingResponse> startRoute(@Header("Authorization") String bearer, @Path("id") int id);

    // Puntos GPS; el servidor descarta los que repiten la última ubicación.
    @POST("mobile/routes/{id}/paths")
    Call<pathsResponse> sendPaths(@Header("Authorization") String bearer, @Path("id") int id, @Body pathsRequest body);

    // Cierra el recorrido con la observación del conductor.
    @POST("mobile/routes/{id}/finish")
    Call<trackingResponse> finishRoute(@Header("Authorization") String bearer, @Path("id") int id, @Body finishRequest body);
}
