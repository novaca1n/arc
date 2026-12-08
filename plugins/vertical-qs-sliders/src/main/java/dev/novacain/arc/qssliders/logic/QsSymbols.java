package dev.novacain.arc.qssliders.logic;

import com.novacain.arc.sdk.services.SymbolCandidate;
import com.novacain.arc.sdk.services.SymbolTable;

import java.util.Collections;
import java.util.List;

/**
 * Declarative OEM/SystemUI symbol tables resolved via {@code SymbolResolver}.
 */
public final class QsSymbols {
    public static final SymbolTable QS_PANEL_EX = classTable(
            "qs.panel_controller_ex",
            "com.nothing.systemui.qs.QSPanelControllerBaseEx"
    );

    public static final SymbolTable QS_BOTTOM_SHEET = classTable(
            "qs.tiles_bottom_sheet_controller",
            "com.nothing.systemui.qs.customize.QSTilesBottomSheetController"
    );

    public static final SymbolTable WORKSPACE = classTable(
            "qs.workspace",
            "com.android.launcher3.Workspace"
    );

    public static final SymbolTable QS_TILE_ITEM_INFO = classTable(
            "qs.tile_item_info",
            "com.android.launcher3.QSTileItemInfo"
    );

    public static final SymbolTable QS_PANEL = classTable(
            "qs.panel",
            "com.android.systemui.qs.QSPanel"
    );

    public static final SymbolTable BRIGHTNESS_UTILS = classTable(
            "qs.brightness_utils",
            "com.android.settingslib.display.BrightnessUtils"
    );

    private QsSymbols() {
    }

    private static SymbolTable classTable(String logicalName, String className) {
        List<SymbolCandidate> fallbacks = Collections.singletonList(
                new SymbolCandidate(className, null, Collections.emptyList())
        );
        return new SymbolTable(logicalName, Collections.emptyMap(), fallbacks);
    }
}
