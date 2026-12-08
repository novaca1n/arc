package dev.novacain.arc.motion;

import org.json.JSONObject;
import org.junit.Test;

import dev.novacain.arc.motion.prefs.MotionConfig;

import static org.junit.Assert.*;

public class AnimConfigMigrationTest {
    @Test
    public void cleanConfigIsVersionedOnce() throws Exception {
        String migrated = MotionConfig.migrateJson("{\"style\":\"custom\"}");
        assertEquals(1, new JSONObject(migrated).getInt("_darcSchema"));
        assertSame(migrated, MotionConfig.migrateJson(migrated));
        assertEquals(MotionConfig.CUSTOM, MotionConfig.fromJson(migrated).style);
    }

    @Test
    public void removesOnlyLegacyKeys() throws Exception {
        String input = "{\"volume\":true,\"volumeHeight\":1,\"volumeY\":2,\"iconResize\":true,\"gravity\":true,\"depth\":true}";
        JSONObject result = new JSONObject(MotionConfig.migrateJson(input));
        assertEquals(2, result.length());
        assertTrue(result.getBoolean("depth"));
    }

    @Test
    public void preservesUnknownObjectsAndQuotes() throws Exception {
        JSONObject result = new JSONObject(MotionConfig.migrateJson("{\"future\":{\"label\":\"a\\\"b\"}}"));
        assertEquals("a\"b", result.getJSONObject("future").getString("label"));
    }

    @Test
    public void malformedInputIsRetainedAndReadAsDefaults() {
        assertEquals("{broken", MotionConfig.migrateJson("{broken"));
        assertEquals(MotionConfig.NOTHING, MotionConfig.fromJson("{broken").style);
        assertNull(MotionConfig.migrateJson(null));
    }
}
