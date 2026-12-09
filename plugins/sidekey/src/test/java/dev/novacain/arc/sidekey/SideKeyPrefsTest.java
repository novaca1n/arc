package dev.novacain.arc.sidekey;

import android.view.KeyEvent;

import com.novacain.arc.sdk.MapPluginPrefs;

import org.junit.Test;

import java.util.Arrays;
import java.util.Map;

import dev.novacain.arc.sidekey.prefs.SideKeyBinding;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

import static org.junit.Assert.*;

public class SideKeyPrefsTest {
    @Test public void defaultsPreserveTheSystemBehavior() {
        SideKeyConfig p = new SideKeyConfig();
        assertFalse(p.enabled); assertFalse(p.remap); assertFalse(p.learned()); assertFalse(p.custom());
    }

    @Test public void aKeyRequiresBothRealCodeAndScanCode() {
        SideKeyConfig p = new SideKeyConfig();
        p.keyCode = KeyEvent.KEYCODE_F12;
        assertFalse(p.learned()); p.scanCode = 88; assertTrue(p.learned());
        assertFalse(p.matches(KeyEvent.KEYCODE_F11, 88)); assertFalse(p.matches(KeyEvent.KEYCODE_F12, 87));
        assertTrue(p.matches(KeyEvent.KEYCODE_F12, 88));
    }

    @Test public void reservedKeysCannotBeLearnedEvenFromModifiedPrefs() {
        for (int code : new int[]{KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_APP_SWITCH, KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_WAKEUP}) {
            SideKeyConfig p = new SideKeyConfig(); p.keyCode = code; p.scanCode = 88;
            assertFalse("reserved code " + code, p.learned()); assertFalse(p.matches(code, 88));
        }
    }

    @Test public void virtualAndUnmappedEventsAreNotCalibrationCandidates() {
        assertFalse(SideKeyConfig.bindable(KeyEvent.KEYCODE_F12, 0, 2));
        assertFalse(SideKeyConfig.bindable(KeyEvent.KEYCODE_F12, 88, -1));
        assertFalse(SideKeyConfig.bindable(-1, 88, 2));
        assertTrue(SideKeyConfig.bindable(KeyEvent.KEYCODE_UNKNOWN, 88, 2));
    }

    @Test public void remappingRequiresOptInLearnedKeyAndCustomBinding() {
        SideKeyConfig p = new SideKeyConfig();
        p.keyCode = KeyEvent.KEYCODE_F12; p.scanCode = 88; p.actions[0] = "torch";
        assertFalse(p.custom()); p.enabled = true; assertFalse(p.custom());
        p.remap = true; assertTrue(p.custom()); p.enabled = false; assertFalse(p.custom());
    }

    @Test public void allStockBindingsStayTransparent() {
        SideKeyConfig p = new SideKeyConfig(); p.enabled = p.remap = true;
        p.keyCode = KeyEvent.KEYCODE_F12; p.scanCode = 88;
        assertFalse(p.custom());
    }

    @Test public void additionalSlotsAreOptInAndCanLaunchScreenClips() {
        SideKeyConfig p = new SideKeyConfig(); p.enabled = p.remap = true;
        p.keyCode = KeyEvent.KEYCODE_F12; p.scanCode = 88;
        assertFalse(p.combinationEnabled(SideKeyConfig.TRIPLE_SLOT));
        assertFalse(p.combinationEnabled(SideKeyConfig.TAP_HOLD_SLOT));
        p.actions[SideKeyConfig.TAP_HOLD_SLOT] = "screen_clips";
        assertTrue(p.combinationEnabled(SideKeyConfig.TAP_HOLD_SLOT));
        assertTrue(p.custom());
        assertTrue(SideKeyConfig.validAction("screen_clips"));
    }

    @Test public void onlyStockAndScreenshotNeedInjectionSupport() {
        SideKeyConfig p = new SideKeyConfig();
        Arrays.fill(p.actions, "none"); assertFalse(p.needsReplay());
        p.actions[1] = "stock"; assertTrue(p.needsReplay());
        p.actions[1] = "screenshot"; assertTrue(p.needsReplay());
        p.actions[1] = "torch"; assertFalse(p.needsReplay());
    }

    @Test public void unknownActionsAreNotAccepted() {
        assertFalse(SideKeyConfig.validAction(null)); assertFalse(SideKeyConfig.validAction("reboot"));
        for (String action : SideKeyConfig.ACTIONS) assertTrue(SideKeyConfig.validAction(action));
    }

    @Test public void enabledModuleWithoutActivationNeedsSetup() {
        assertTrue(SideKeyConfig.needsSetup(true, 0, Arrays.asList("system")));
    }

    @Test public void activationAloneDoesNotConfirmScope() {
        assertTrue(SideKeyConfig.needsSetup(true, 1, null));
        assertTrue(SideKeyConfig.needsSetup(true, 1, Arrays.asList("com.android.systemui")));
    }

    @Test public void disabledFeatureDoesNotNeedFrameworkScope() {
        assertFalse(SideKeyConfig.needsSetup(false, 0, null));
    }

    @Test public void confirmedSetupDoesNotNeedReapplying() {
        assertFalse(SideKeyConfig.needsSetup(true, 1, Arrays.asList("system")));
    }

    @Test public void initializationDistinguishesMissingStages() {
        long stamp = SideKeyConfig.runtimeStamp(72);
        assertEquals(SideKeyConfig.InitStatus.NOT_APPLIED, SideKeyConfig.initStatus(0, 72, 72, 72, stamp, stamp));
        assertEquals(SideKeyConfig.InitStatus.POLICY_MISSING, SideKeyConfig.initStatus(1, 72, 71, 72, stamp, stamp));
        assertEquals(SideKeyConfig.InitStatus.POLICY_MISSING, SideKeyConfig.initStatus(1, -1, -1, -1, stamp, stamp));
        assertEquals(SideKeyConfig.InitStatus.UI_MISSING, SideKeyConfig.initStatus(1, 72, 72, 71, stamp, stamp));
        assertEquals(SideKeyConfig.InitStatus.UPDATE_PENDING, SideKeyConfig.initStatus(1, 72, 72, 72, -1, stamp));
        assertEquals(SideKeyConfig.InitStatus.UPDATE_PENDING,
                SideKeyConfig.initStatus(1, 72, 72, 72, stamp, SideKeyConfig.runtimeStamp(71)));
        assertEquals(SideKeyConfig.InitStatus.INITIALIZED, SideKeyConfig.initStatus(1, 72, 72, 72, stamp, stamp));
    }

    @Test public void learningDoesNotDependOnFeedbackWindow() {
        assertEquals(SideKeyConfig.InitStatus.UI_MISSING, SideKeyConfig.initStatus(1, 72, 72, -2, -1, -1));
        assertTrue(SideKeyConfig.canLearn(1, 72, 72));
        assertFalse(SideKeyConfig.canLearn(0, 72, 72));
        assertFalse(SideKeyConfig.canLearn(1, 72, 71));
        assertFalse(SideKeyConfig.canLearn(1, -1, -1));
    }

    @Test public void vectorFrameworkScopeIsDistinctFromLegacyAndroidName() {
        assertEquals("system", SideKeyConfig.VECTOR_FRAMEWORK_SCOPE);
        assertTrue(SideKeyConfig.needsSetup(true, 1, Arrays.asList("android")));
        assertFalse(SideKeyConfig.needsSetup(true, 1, Arrays.asList("system")));
        assertFalse(SideKeyConfig.needsSetup(true, 1, Arrays.asList("system", "android")));
    }

    @Test public void playerIsOptInAndDoesNotReplaceMediaOrRequireReplayByItself() {
        assertTrue(SideKeyConfig.validAction("player"));
        assertTrue(SideKeyConfig.validAction("media"));
        SideKeyConfig p = new SideKeyConfig();
        Arrays.fill(p.actions, "player");
        assertFalse(p.custom()); assertFalse(p.needsReplay());
        p.keyCode = KeyEvent.KEYCODE_F12; p.scanCode = 88; p.enabled = p.remap = true;
        assertTrue(p.custom());
    }

    @Test public void pluginPrefsRoundTripAndUiSchemaOverlay() {
        MapPluginPrefs prefs = new MapPluginPrefs(Map.of(
                "enabled", true,
                "remap", true,
                "elasticity", 80,
                "action_single", "player",
                "key_code", KeyEvent.KEYCODE_F12,
                "scan_code", 88
        ));
        SideKeyConfig cfg = SideKeyConfig.fromPrefs(prefs);
        assertTrue(cfg.enabled);
        assertTrue(cfg.remap);
        assertEquals(0.80f, cfg.elasticity, 0.001f);
        assertEquals("player", cfg.actions[0]);
        assertTrue(cfg.custom());
    }

    @Test public void persistedBindingClearsOnlyItsOwnLearningRequest() {
        var binding = new SideKeyBinding(24, 13_000L, KeyEvent.KEYCODE_UNKNOWN, 250);
        var prefs = new MapPluginPrefs(Map.of(
                "learn_until", 13_000L,
                "learn_boot", 24,
                "key_code", KeyEvent.KEYCODE_F12,
                "scan_code", 88,
                SideKeyBinding.PREF_KEY, binding.encode()
        ));
        var config = SideKeyConfig.fromPrefs(prefs);
        assertTrue(config.matches(KeyEvent.KEYCODE_UNKNOWN, 250));
        assertEquals(0L, config.learnUntil);

        var newer = SideKeyConfig.fromPrefs(new MapPluginPrefs(Map.of(
                "learn_until", 14_000L, "learn_boot", 24,
                SideKeyBinding.PREF_KEY, binding.encode()
        )));
        assertEquals(14_000L, newer.learnUntil);
        assertTrue(newer.matches(KeyEvent.KEYCODE_UNKNOWN, 250));
    }
}
