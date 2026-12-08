package dev.novacain.arc.deskmode.logic;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Open-Meteo geocoding and current conditions client.
 */
public final class WeatherClient {
    public enum Scene {
        CLEAR("Clear", "Ясно"),
        CLOUD("Cloudy", "Облачно"),
        FOG("Fog", "Туман"),
        RAIN("Rain", "Дождь"),
        SNOW("Snow", "Снег"),
        STORM("Thunderstorm", "Гроза");

        public final String en;
        public final String ru;

        Scene(String en, String ru) {
            this.en = en;
            this.ru = ru;
        }

        public static Scene forCode(int code) {
            switch (code) {
                case 0:
                case 1:
                    return CLEAR;
                case 45:
                case 48:
                    return FOG;
                case 51:
                case 53:
                case 55:
                case 56:
                case 57:
                case 61:
                case 63:
                case 65:
                case 66:
                case 67:
                case 80:
                case 81:
                case 82:
                    return RAIN;
                case 71:
                case 73:
                case 75:
                case 77:
                case 85:
                case 86:
                    return SNOW;
                case 95:
                case 96:
                case 99:
                    return STORM;
                default:
                    return CLOUD;
            }
        }
    }

    public static final class Place {
        public final String name;
        public final double latitude;
        public final double longitude;

        public Place(String name, double latitude, double longitude) {
            this.name = name;
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    public static final class Current {
        public final int degrees;
        public final Scene scene;
        public final boolean day;
        public final long readAt;

        public Current(int degrees, Scene scene, boolean day, long readAt) {
            this.degrees = degrees;
            this.scene = scene;
            this.day = day;
            this.readAt = readAt;
        }
    }

    private WeatherClient() {
    }

    public static List<Place> find(String city, String language) throws Exception {
        String name = URLEncoder.encode(city, StandardCharsets.UTF_8);
        String lang = URLEncoder.encode(language, StandardCharsets.UTF_8);
        JSONArray rows = get("https://geocoding-api.open-meteo.com/v1/search?count=8&language=" + lang + "&name=" + name)
                .optJSONArray("results");
        List<Place> results = new ArrayList<>();
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String locality = row.getString("name");
            for (String field : new String[]{"admin1", "country"}) {
                String suffix = row.optString(field);
                if (!suffix.isBlank() && !locality.contains(suffix)) locality += ", " + suffix;
            }
            results.add(new Place(locality, row.getDouble("latitude"), row.getDouble("longitude")));
        }
        return results;
    }

    public static Current current(Place place) throws Exception {
        String url = String.format(
                Locale.ROOT,
                "https://api.open-meteo.com/v1/forecast?latitude=%.5f&longitude=%.5f&current=temperature_2m,weather_code,is_day",
                place.latitude,
                place.longitude
        );
        JSONObject now = get(url).getJSONObject("current");
        return new Current(
                (int) Math.round(now.getDouble("temperature_2m")),
                Scene.forCode(now.getInt("weather_code")),
                now.getInt("is_day") == 1,
                System.currentTimeMillis()
        );
    }

    private static JSONObject get(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(6000);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Weather service unavailable");
            try (InputStream input = connection.getInputStream()) {
                byte[] body = input.readNBytes(262145);
                if (body.length > 262144) throw new IOException("Weather response too large");
                return new JSONObject(new String(body, StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }
}
