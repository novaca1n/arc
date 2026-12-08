package dev.novacain.arc.sidekey;

import android.media.AudioManager;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;

import dev.novacain.arc.sidekey.logic.SideKeyRinger;

import static org.junit.Assert.*;

public class SideKeyRingerIconTest {
    @Test public void normalUsesSpeakerWithWaves() {
        assertEquals("ringer_sound", SideKeyRinger.ringerIcon(AudioManager.RINGER_MODE_NORMAL));
    }

    @Test public void vibrateUsesPhoneWithMotionLines() {
        assertEquals("ringer_vibrate", SideKeyRinger.ringerIcon(AudioManager.RINGER_MODE_VIBRATE));
    }

    @Test public void silentUsesMutedSpeaker() {
        assertEquals("ringer_silent", SideKeyRinger.ringerIcon(AudioManager.RINGER_MODE_SILENT));
    }

    @Test public void statesAreDistinctAndUnknownIsNotFalselyReportedAsSilent() {
        assertEquals(3, new HashSet<>(Arrays.asList(
                SideKeyRinger.ringerIcon(0),
                SideKeyRinger.ringerIcon(1),
                SideKeyRinger.ringerIcon(2)
        )).size());
        assertEquals("error", SideKeyRinger.ringerIcon(-1));
        assertEquals("error", SideKeyRinger.ringerIcon(99));
    }
}
