package dev.novacain.arc.motion.prefs;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Typed JSON configuration field reader/writer for {@link MotionConfig}.
 */
public final class MotionConfigStore {
    private MotionConfigStore() {}

    @FunctionalInterface
    public interface Decoder<V> {
        V read(JSONObject json, String key, V fallback);
    }

    public record Field<T, V>(
            String key,
            V fallback,
            Decoder<V> decoder,
            Function<T, V> get,
            BiConsumer<T, V> set
    ) {
        public void read(JSONObject json, T target) {
            set.accept(target, decoder.read(json, key, fallback));
        }

        public void write(JSONObject json, T source) throws JSONException {
            json.put(key, get.apply(source));
        }
    }

    public static <T> Field<T, Float> decimal(
            String key,
            float fallback,
            float min,
            float max,
            Function<T, Float> get,
            BiConsumer<T, Float> set
    ) {
        return new Field<>(key, fallback, (json, name, value) -> {
            float decoded = (float) json.optDouble(name, value);
            return Float.isNaN(decoded) ? min : Math.max(min, Math.min(max, decoded));
        }, get, set);
    }

    public static <T> Field<T, Boolean> flag(
            String key,
            boolean fallback,
            Function<T, Boolean> get,
            BiConsumer<T, Boolean> set
    ) {
        return new Field<>(key, fallback, JSONObject::optBoolean, get, set);
    }

    public static JSONObject parse(String json) {
        if (json == null || json.isEmpty()) return null;
        try {
            return new JSONObject(json);
        } catch (JSONException malformed) {
            return null;
        }
    }

    public static <T> void read(List<Field<T, ?>> fields, JSONObject json, T target) {
        for (Field<T, ?> field : fields) {
            field.read(json, target);
        }
    }

    public static <T> String write(List<Field<T, ?>> fields, JSONObject json, T source) {
        try {
            for (Field<T, ?> field : fields) {
                field.write(json, source);
            }
            return json.toString();
        } catch (JSONException invalidValue) {
            return "{}";
        }
    }
}
