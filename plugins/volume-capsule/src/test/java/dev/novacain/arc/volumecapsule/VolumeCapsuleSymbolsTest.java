package dev.novacain.arc.volumecapsule;

import com.novacain.arc.sdk.services.DefaultSymbolResolver;

import org.junit.Test;

import dev.novacain.arc.volumecapsule.hooks.VolumeCapsuleSymbols;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class VolumeCapsuleSymbolsTest {
    @Test
    public void degradesGracefullyWhenSystemUiDialogIsAbsent() {
        DefaultSymbolResolver resolver = new DefaultSymbolResolver();
        VolumeCapsuleSymbols symbols = VolumeCapsuleSymbols.resolve(resolver, getClass().getClassLoader());

        assertFalse(symbols.canHookDialog());
        assertTrue(resolver.missingSymbols().contains("systemui.VolumeDialogImpl"));
        assertTrue(resolver.missingSymbols().contains("systemui.VolumeDialogImpl.mDialogView"));
    }
}
