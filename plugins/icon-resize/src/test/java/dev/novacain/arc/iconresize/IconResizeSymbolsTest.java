package dev.novacain.arc.iconresize;

import com.novacain.arc.sdk.services.DefaultSymbolResolver;

import org.junit.Test;

import dev.novacain.arc.iconresize.hooks.IconResizeSymbols;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class IconResizeSymbolsTest {
    @Test
    public void degradesGracefullyWhenLauncherR8SymbolsAreMissing() {
        DefaultSymbolResolver resolver = new DefaultSymbolResolver();
        IconResizeSymbols symbols = IconResizeSymbols.resolve(resolver, getClass().getClassLoader());

        assertFalse(symbols.canHookIcons());
        assertFalse(symbols.canHookCornerFrame());
        assertFalse(symbols.canHookFolderCapsule());
        assertTrue(resolver.missingSymbols().contains("launcher.popup.ReduceShortcut"));
        assertTrue(resolver.missingSymbols().contains("launcher.BubbleTextView"));
        assertTrue(resolver.missingSymbols().contains("launcher.BigFolderIcon"));
    }
}
