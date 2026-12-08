package dev.novacain.arc.iconresize.hooks;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.MotionEvent;

import com.novacain.arc.sdk.services.SymbolCandidate;
import com.novacain.arc.sdk.services.SymbolResolver;
import com.novacain.arc.sdk.services.SymbolTable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

/**
 * Isolates fragile R8 / Nothing Launcher / Launcher3 symbols for `icon-resize` via [SymbolResolver].
 */
public final class IconResizeSymbols {
    private static final String REDUCE_CLASS = "com.nothing.launcher.popup.z$d";
    private static final String BUBBLE_CLASS = "com.android.launcher3.BubbleTextView";
    private static final String ITEM_INFO_CLASS = "com.android.launcher3.model.data.ItemInfo";
    private static final String WS_ITEM_CLASS = "com.android.launcher3.model.data.WorkspaceItemInfo";
    private static final String FOLDER_INFO_CLASS = "com.android.launcher3.model.data.FolderInfo";
    private static final String WORKSPACE_CLASS = "com.android.launcher3.Workspace";
    private static final String POPUP_CLASS = "com.android.launcher3.popup.PopupContainerWithArrow";
    private static final String ARROW_POPUP_CLASS = "com.android.launcher3.popup.ArrowPopup";
    private static final String NT_POPUP_CLASS = "com.nothing.launcher.popup.NTPopupContainer";
    private static final String BIG_FOLDER_CLASS = "com.android.launcher3.folder.BigFolderIcon";
    private static final String BIG_FOLDER_CONTAINER_CLASS = "com.nothing.launcher.folder.BigFolderIconContainer";
    private static final String PREVIEW_BG_CLASS = "com.android.launcher3.folder.PreviewBackground";
    private static final String ITEM_CLICK_CLASS = "com.android.launcher3.touch.ItemClickHandler";

    private static SymbolTable cls(String logical, String name) {
        return new SymbolTable(logical, Collections.emptyMap(),
                List.of(new SymbolCandidate(name, null, Collections.emptyList())));
    }

    private static SymbolTable fld(String logical, String clsName, String fieldName) {
        return new SymbolTable(logical, Collections.emptyMap(),
                List.of(new SymbolCandidate(clsName, fieldName, Collections.emptyList())));
    }

    private static SymbolTable mth(String logical, String clsName, String methodName, List<String> params) {
        return new SymbolTable(logical, Collections.emptyMap(),
                List.of(new SymbolCandidate(clsName, methodName, params)));
    }

    public final Class<?> reduceShortcut;
    public final Class<?> bubbleTextView;
    public final Class<?> itemInfo;
    public final Class<?> workspaceItemInfo;
    public final Class<?> folderInfo;
    public final Class<?> workspace;
    public final Class<?> popupContainer;
    public final Class<?> arrowPopup;
    public final Class<?> ntPopupContainer;
    public final Class<?> bigFolderIcon;
    public final Class<?> bigFolderIconContainer;
    public final Class<?> previewBackground;
    public final Class<?> itemClickHandler;

    public final Field spanXField;
    public final Field spanYField;
    public final Field containerField;
    public final Field bitmapField;
    public final Field reducePopupField;
    public final Field reduceViewField;

    public final Method getIconMethod;
    public final Method bubbleOnDrawMethod;
    public final Method bubbleGetIconBoundsMethod;
    public final Method bubbleGetIconSizeMethod;
    public final Method reduceCloseMethod;
    public final Method popupInterceptMethod;

    private IconResizeSymbols(
            Class<?> reduceShortcut,
            Class<?> bubbleTextView,
            Class<?> itemInfo,
            Class<?> workspaceItemInfo,
            Class<?> folderInfo,
            Class<?> workspace,
            Class<?> popupContainer,
            Class<?> arrowPopup,
            Class<?> ntPopupContainer,
            Class<?> bigFolderIcon,
            Class<?> bigFolderIconContainer,
            Class<?> previewBackground,
            Class<?> itemClickHandler,
            Field spanXField,
            Field spanYField,
            Field containerField,
            Field bitmapField,
            Field reducePopupField,
            Field reduceViewField,
            Method getIconMethod,
            Method bubbleOnDrawMethod,
            Method bubbleGetIconBoundsMethod,
            Method bubbleGetIconSizeMethod,
            Method reduceCloseMethod,
            Method popupInterceptMethod
    ) {
        this.reduceShortcut = reduceShortcut;
        this.bubbleTextView = bubbleTextView;
        this.itemInfo = itemInfo;
        this.workspaceItemInfo = workspaceItemInfo;
        this.folderInfo = folderInfo;
        this.workspace = workspace;
        this.popupContainer = popupContainer;
        this.arrowPopup = arrowPopup;
        this.ntPopupContainer = ntPopupContainer;
        this.bigFolderIcon = bigFolderIcon;
        this.bigFolderIconContainer = bigFolderIconContainer;
        this.previewBackground = previewBackground;
        this.itemClickHandler = itemClickHandler;
        this.spanXField = spanXField;
        this.spanYField = spanYField;
        this.containerField = containerField;
        this.bitmapField = bitmapField;
        this.reducePopupField = reducePopupField;
        this.reduceViewField = reduceViewField;
        this.getIconMethod = getIconMethod;
        this.bubbleOnDrawMethod = bubbleOnDrawMethod;
        this.bubbleGetIconBoundsMethod = bubbleGetIconBoundsMethod;
        this.bubbleGetIconSizeMethod = bubbleGetIconSizeMethod;
        this.reduceCloseMethod = reduceCloseMethod;
        this.popupInterceptMethod = popupInterceptMethod;
    }

    public static IconResizeSymbols resolve(SymbolResolver resolver, ClassLoader cl) {
        Class<?> reduce = resolver.resolveClass(cls("launcher.popup.ReduceShortcut", REDUCE_CLASS), cl, null);
        Class<?> bubble = resolver.resolveClass(cls("launcher.BubbleTextView", BUBBLE_CLASS), cl, null);
        Class<?> item = resolver.resolveClass(cls("launcher.ItemInfo", ITEM_INFO_CLASS), cl, null);
        Class<?> wsItem = resolver.resolveClass(cls("launcher.WorkspaceItemInfo", WS_ITEM_CLASS), cl, null);
        Class<?> folder = resolver.resolveClass(cls("launcher.FolderInfo", FOLDER_INFO_CLASS), cl, null);
        Class<?> ws = resolver.resolveClass(cls("launcher.Workspace", WORKSPACE_CLASS), cl, null);
        Class<?> popup = resolver.resolveClass(cls("launcher.PopupContainerWithArrow", POPUP_CLASS), cl, null);
        Class<?> arrow = resolver.resolveClass(cls("launcher.ArrowPopup", ARROW_POPUP_CLASS), cl, null);
        Class<?> nt = resolver.resolveClass(cls("launcher.NTPopupContainer", NT_POPUP_CLASS), cl, null);
        Class<?> bigFolder = resolver.resolveClass(cls("launcher.BigFolderIcon", BIG_FOLDER_CLASS), cl, null);
        Class<?> bigFolderBox = resolver.resolveClass(cls("launcher.BigFolderIconContainer", BIG_FOLDER_CONTAINER_CLASS), cl, null);
        Class<?> previewBg = resolver.resolveClass(cls("launcher.PreviewBackground", PREVIEW_BG_CLASS), cl, null);
        Class<?> clickHandler = resolver.resolveClass(cls("launcher.ItemClickHandler", ITEM_CLICK_CLASS), cl, null);

        Field spanX = resolver.resolveField(fld("launcher.ItemInfo.spanX", ITEM_INFO_CLASS, "spanX"), cl, null);
        Field spanY = resolver.resolveField(fld("launcher.ItemInfo.spanY", ITEM_INFO_CLASS, "spanY"), cl, null);
        Field container = resolver.resolveField(fld("launcher.ItemInfo.container", ITEM_INFO_CLASS, "container"), cl, null);
        Field bitmap = resolver.resolveField(fld("launcher.WorkspaceItemInfo.bitmap", WS_ITEM_CLASS, "bitmap"), cl, null);
        Field reducePopup = resolver.resolveField(fld("launcher.popup.ReduceShortcut.a", REDUCE_CLASS, "a"), cl, null);
        Field reduceView = resolver.resolveField(fld("launcher.popup.ReduceShortcut.b", REDUCE_CLASS, "b"), cl, null);

        Method getIcon = resolver.resolveMethod(mth("launcher.BubbleTextView.getIcon", BUBBLE_CLASS, "getIcon", Collections.emptyList()), cl, null);
        Method onDraw = resolver.resolveMethod(mth("launcher.BubbleTextView.onDraw", BUBBLE_CLASS, "onDraw", List.of(Canvas.class.getName())), cl, null);
        Method getBounds = resolver.resolveMethod(mth("launcher.BubbleTextView.getIconBounds", BUBBLE_CLASS, "getIconBounds", List.of("int", Rect.class.getName())), cl, null);
        Method getSize = resolver.resolveMethod(mth("launcher.BubbleTextView.getIconSize", BUBBLE_CLASS, "getIconSize", Collections.emptyList()), cl, null);
        Method closeMenu = resolver.resolveMethod(mth("launcher.popup.ReduceShortcut.E", REDUCE_CLASS, "E", List.of("boolean")), cl, null);
        Method intercept = resolver.resolveMethod(mth("launcher.PopupContainerWithArrow.onControllerInterceptTouchEvent", POPUP_CLASS, "onControllerInterceptTouchEvent", List.of(MotionEvent.class.getName())), cl, null);

        return new IconResizeSymbols(
                reduce, bubble, item, wsItem, folder, ws, popup, arrow, nt,
                bigFolder, bigFolderBox, previewBg, clickHandler,
                spanX, spanY, container, bitmap, reducePopup, reduceView,
                getIcon, onDraw, getBounds, getSize, closeMenu, intercept
        );
    }

    public boolean canHookIcons() {
        return bubbleTextView != null
                && itemInfo != null
                && workspaceItemInfo != null
                && spanXField != null
                && spanYField != null
                && containerField != null
                && bubbleOnDrawMethod != null;
    }

    public boolean canHookCornerFrame() {
        return workspace != null && popupContainer != null && arrowPopup != null && ntPopupContainer != null;
    }

    public boolean canHookFolderCapsule() {
        return bigFolderIcon != null && bigFolderIconContainer != null && previewBackground != null && folderInfo != null;
    }

    public boolean isFolder(Object tag) {
        return folderInfo != null && folderInfo.isInstance(tag);
    }
}
