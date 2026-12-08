package dev.novacain.arc.gravity;

import com.novacain.arc.sdk.MapPluginPrefs;
import com.novacain.arc.sdk.UiSchemaItem;
import com.novacain.arc.sdk.UiSchemaParser;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.novacain.arc.gravity.logic.GravitySimulation;
import dev.novacain.arc.gravity.logic.PhysicsWorld;
import dev.novacain.arc.gravity.prefs.GravityConfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GravityPhysicsTest {
    @Test
    public void configClampsAndReadsPrefs() {
        Map<String, Object> raw = new HashMap<>();
        raw.put("enabled", true);
        raw.put("gravityScale", 5.0f);
        raw.put("shakeThreshold", 2.0f);

        GravityConfig cfg = GravityConfig.fromPrefs(new MapPluginPrefs(raw, new HashMap<>()));
        assertTrue(cfg.enabled);
        assertEquals(3.0f, cfg.gravityScale, 0.001f);
        assertEquals(8.0f, cfg.shakeThreshold, 0.001f);
    }

    @Test
    public void flatScreenTiltInvariantAddsDownwardBias() {
        PhysicsWorld world = new PhysicsWorld(1);
        GravitySimulation.applyEffectiveGravity(world, 0f, 0f, 1.7f);
        assertEquals(0f, world.gx, 0.001f);
        assertEquals(GravitySimulation.MIN_FLAT_GRAVITY * 1.7f, world.gy, 0.001f);

        GravitySimulation.applyEffectiveGravity(world, 0f, 9.8f, 1.7f);
        assertEquals(9.8f * 1.7f, world.gy, 0.001f);
    }

    @Test
    public void box2dLiteSettlesOnFloorAndSleepMonitorSleepsAndWakes() {
        PhysicsWorld world = new PhysicsWorld(3);
        // 0 and 1: dynamic icon boxes; 2: static floor
        world.bodies[0].set(0.3f, 0.3f, 0.9f);
        world.bodies[0].x = 1.0f;
        world.bodies[0].y = 1.0f;
        world.bodies[1].set(0.3f, 0.3f, 0.9f);
        world.bodies[1].x = 1.05f;
        world.bodies[1].y = 0.4f;
        world.bodies[2].set(4.0f, 1.0f, 0f);
        world.bodies[2].x = 1.0f;
        world.bodies[2].y = 2.5f; // floor top at y = 2.0

        GravitySimulation.SleepMonitor sleep = new GravitySimulation.SleepMonitor();
        boolean slept = false;
        for (int i = 0; i < 600; i++) {
            GravitySimulation.applyEffectiveGravity(world, 0f, 9.8f, 1.7f);
            world.step(GravitySimulation.DT);
            if (sleep.update(GravitySimulation.maxBodyMotion(world, 2), false)) {
                slept = true;
                break;
            }
        }
        assertTrue("Bodies should settle and trigger sleep", slept);
        assertTrue(world.bodies[0].y < 2.0f);
        assertTrue(world.bodies[1].y < 2.0f);

        // Tilting phone wakes sleeping simulation
        assertTrue(GravitySimulation.shouldWakeOnGravityChange(sleep.isSleeping(), 0f, 9.8f, 1.0f, 9.8f));
        assertFalse(GravitySimulation.shouldWakeOnGravityChange(sleep.isSleeping(), 0f, 9.8f, 0.1f, 9.8f));
        sleep.wake();
        assertFalse(sleep.isSleeping());
    }

    @Test
    public void shakeDetectorHitTestAndReturnSpringWork() {
        GravitySimulation.ShakeDetector detector = new GravitySimulation.ShakeDetector();
        assertFalse(detector.onSample(25f, 0f, 0f, 1000L, 11f));
        assertFalse(detector.onSample(25f, 0f, 0f, 1050L, 11f)); // <110ms debounce
        assertFalse(detector.onSample(25f, 0f, 0f, 1200L, 11f));
        assertTrue(detector.onSample(25f, 0f, 0f, 1400L, 11f));  // 3rd peak within 900ms

        PhysicsWorld world = new PhysicsWorld(1);
        world.bodies[0].set(0.4f, 0.4f, 1f);
        world.bodies[0].x = 1.0f;
        world.bodies[0].y = 1.0f;
        assertEquals(0, GravitySimulation.hitTest(world, 1, 480f, 480f));
        assertEquals(-1, GravitySimulation.hitTest(world, 1, 960f, 960f));

        long dur = GravitySimulation.springReturnDurationMs();
        assertTrue(dur > 200L);
        assertEquals(1f, GravitySimulation.springReturnFactor(0L, dur), 0.001f);
        assertEquals(0f, GravitySimulation.springReturnFactor(dur, dur), 0.001f);
    }

    @Test
    public void manifestUiSchemaParsesCleanly() throws Exception {
        Path manifestPath = Path.of("manifest.json");
        if (!Files.exists(manifestPath)) {
            manifestPath = Path.of("plugins/home-screen-gravity/manifest.json");
        }
        JSONObject root = new JSONObject(Files.readString(manifestPath));
        List<UiSchemaItem> items = UiSchemaParser.INSTANCE.parse(root.getJSONArray("uiSchema"));
        assertEquals(3, items.size());
    }
}
