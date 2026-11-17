package com.example.rsu_app.util;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import okhttp3.ResponseBody;
import retrofit2.Response;

/** Lee el "message" (y los errores de validación) de una respuesta de error de Laravel. */
public final class apiErrors {

    private apiErrors() {}

    public static String message(Response<?> response, String fallback) {
        JsonObject json = body(response);
        if (json != null && json.has("message") && json.get("message").isJsonPrimitive()) {
            String m = json.get("message").getAsString();
            if (!m.trim().isEmpty()) return m;
        }
        return fallback;
    }

    /** Primer mensaje de validación (422) de un campo, o null. */
    public static String field(Response<?> response, String field) {
        JsonObject json = body(response);
        if (json == null || !json.has("errors") || !json.get("errors").isJsonObject()) return null;
        JsonElement list = json.getAsJsonObject("errors").get(field);
        if (list == null || !list.isJsonArray() || list.getAsJsonArray().size() == 0) return null;
        return list.getAsJsonArray().get(0).getAsString();
    }

    // El cuerpo de error solo se puede leer una vez: se guarda en caché por respuesta.
    private static final java.util.WeakHashMap<Response<?>, JsonObject> cache = new java.util.WeakHashMap<>();

    private static synchronized JsonObject body(Response<?> response) {
        if (cache.containsKey(response)) return cache.get(response);
        JsonObject json = null;
        try {
            ResponseBody error = response.errorBody();
            if (error != null) {
                JsonElement parsed = JsonParser.parseString(error.string());
                if (parsed.isJsonObject()) json = parsed.getAsJsonObject();
            }
        } catch (Exception ignored) {
            // Respuesta sin JSON: se usa el mensaje por defecto.
        }
        cache.put(response, json);
        return json;
    }
}
