package com.example.rsu_app.api;

import okhttp3.OkHttpClient;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class apiClient {

    // 10.0.2.2 es la forma en que el emulador llega a tu PC.
    public static final String BASE_URL = "http://10.0.2.2:8000/api/";

    private static Retrofit retrofit;

    public static apiService getService() {
        if (retrofit == null) {
            // Laravel solo responde errores en JSON (422, 401...) si la peticion
            // lo pide; sin esta cabecera redirige (302) a una pagina HTML.
            OkHttpClient client = new OkHttpClient.Builder()
                    .addInterceptor(chain -> chain.proceed(
                            chain.request().newBuilder()
                                    .header("Accept", "application/json")
                                    .build()))
                    .build();

            retrofit = new Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
        }
        return retrofit.create(apiService.class);
    }
}
