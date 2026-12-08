package dev.novacain.arc.settingsentry;

import com.novacain.arc.sdk.services.DefaultSymbolResolver;

import org.junit.Test;

import dev.novacain.arc.settingsentry.hooks.SettingsEntrySymbols;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SettingsEntrySymbolsTest {
    @Test
    public void degradesGracefullyWhenSettingsClassesAreMissing() {
        DefaultSymbolResolver resolver = new DefaultSymbolResolver();
        SettingsEntrySymbols symbols = SettingsEntrySymbols.resolve(resolver, getClass().getClassLoader());

        assertFalse(symbols.canAddRow());
        assertFalse(symbols.canHighlight());
        assertTrue(resolver.missingSymbols().contains("settings.TopLevelSettings"));
        assertTrue(resolver.missingSymbols().contains("settings.HomepagePreference"));
    }
}
