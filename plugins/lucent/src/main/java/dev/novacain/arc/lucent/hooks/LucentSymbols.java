package dev.novacain.arc.lucent.hooks;

import com.novacain.arc.sdk.services.SymbolCandidate;
import com.novacain.arc.sdk.services.SymbolTable;

import java.util.Collections;
import java.util.List;

/**
 * Declarative symbol tables for Nothing Launcher classes hooked by Lucent.
 */
public final class LucentSymbols {
    private LucentSymbols() {}

    public static final SymbolTable PREVIEW_BACKGROUND = table(
            "lucent.PreviewBackground",
            "com.android.launcher3.folder.PreviewBackground"
    );
    public static final SymbolTable FOLDER_ANIMATION_MANAGER = table(
            "lucent.NTFolderAnimationManager",
            "com.android.launcher3.folder.NTFolderAnimationManager"
    );
    public static final SymbolTable FOLDER = table(
            "lucent.Folder",
            "com.android.launcher3.folder.Folder"
    );
    public static final SymbolTable LAUNCHER = table(
            "lucent.Launcher",
            "com.android.launcher3.Launcher"
    );
    public static final SymbolTable APP_WIDGET_HOST_VIEW = table(
            "lucent.LauncherAppWidgetHostView",
            "com.android.launcher3.widget.LauncherAppWidgetHostView"
    );
    public static final SymbolTable CARD_HOST_VIEW = table(
            "lucent.BaseLauncherCardHostView",
            "com.nothing.launcher.card.BaseLauncherCardHostView"
    );

    private static SymbolTable table(String logicalName, String className) {
        return new SymbolTable(
                logicalName,
                Collections.emptyMap(),
                List.of(new SymbolCandidate(className, null, Collections.emptyList()))
        );
    }
}
