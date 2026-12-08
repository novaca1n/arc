package dev.novacain.arc.iconresize.hooks;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.Toast;

import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;

import java.util.Locale;

/**
 * Applies icon and folder span changes via Nothing Launcher's `ResizeManager` (`b`/`c`/`n`/`l`/`s`/`z`/`E`/`F`).
 */
public final class ResizeApplier {
    private ResizeApplier() {}

    public static void apply(
            Activity launcher,
            View view,
            int sx,
            int sy,
            IconResizeSymbols symbols,
            ArcLogger logger
    ) {
        if (symbols.isFolder(view.getTag())) {
            applyFolder(launcher, view, sx, sy, symbols, logger);
            return;
        }
        try {
            Object info = view.getTag();
            int cx = symbols.spanXField.getInt(info);
            int cy = symbols.spanYField.getInt(info);
            if (cx == sx && cy == sy) return;

            Object rm = XposedHelpers.callMethod(launcher, "getResizeManager");
            if (cx == 1 && cy == 1 && sx == 2 && sy == 2) {
                XposedHelpers.callMethod(rm, "E", view);
                return;
            }
            if (cx != 1 || cy != 1) {
                if (symbols.bitmapField != null) {
                    symbols.bitmapField.set(info, XposedHelpers.callMethod(rm, "s", info, false));
                }
                XposedHelpers.callMethod(rm, "z", info, view, true);
            }
            if (sx == 1 && sy == 1) {
                pop(view);
                return;
            }
            Object ws = XposedHelpers.callMethod(launcher, "getWorkspace");
            Object cell = XposedHelpers.callMethod(ws, "getScreenWithId", XposedHelpers.getIntField(info, "screenId"));
            if (cell == null) return;
            Object lp = view.getLayoutParams();
            int ow = XposedHelpers.getIntField(rm, "b");
            int oh = XposedHelpers.getIntField(rm, "c");
            Object result;
            try {
                XposedHelpers.setIntField(rm, "b", sx);
                XposedHelpers.setIntField(rm, "c", sy);
                result = XposedHelpers.callMethod(rm, "n", cell, lp);
                if (!Boolean.TRUE.equals(XposedHelpers.callMethod(result, "d"))) {
                    XposedHelpers.callMethod(rm, "l", cell, view, lp, result);
                }
            } finally {
                XposedHelpers.setIntField(rm, "b", ow);
                XposedHelpers.setIntField(rm, "c", oh);
            }
            if ((Integer) XposedHelpers.callMethod(result, "c") <= -1) {
                showOutOfSpace(launcher);
                return;
            }
            XposedHelpers.setIntField(info, "resizeCellX", XposedHelpers.getIntField(info, "cellX"));
            XposedHelpers.setIntField(info, "resizeCellY", XposedHelpers.getIntField(info, "cellY"));
            XposedHelpers.setBooleanField(info, "useResizeCoords", true);
            int nx = (Integer) XposedHelpers.callMethod(result, "a");
            int ny = (Integer) XposedHelpers.callMethod(result, "b");
            XposedHelpers.setIntField(info, "cellX", nx);
            XposedHelpers.setIntField(info, "cellY", ny);
            symbols.spanXField.setInt(info, sx);
            symbols.spanYField.setInt(info, sy);
            XposedHelpers.setIntField(info, "minSpanX", sx);
            XposedHelpers.setIntField(info, "minSpanY", sy);
            XposedHelpers.callMethod(lp, "setCellX", nx);
            XposedHelpers.callMethod(lp, "setCellY", ny);
            XposedHelpers.setIntField(lp, "cellHSpan", sx);
            XposedHelpers.setIntField(lp, "cellVSpan", sy);
            XposedHelpers.callMethod(rm, "z", info, view, false);
            pop(view);
        } catch (Throwable t) {
            logger.w("icon-resize: apply failed", t);
        }
    }

    private static void applyFolder(
            Activity launcher,
            View view,
            int sx,
            int sy,
            IconResizeSymbols symbols,
            ArcLogger logger
    ) {
        try {
            Object info = view.getTag();
            int cx = symbols.spanXField.getInt(info);
            int cy = symbols.spanYField.getInt(info);
            if (cx == sx && cy == sy) return;
            Object rm = XposedHelpers.callMethod(launcher, "getResizeManager");
            if (cx > 1 && sx > 1) {
                bigToBig(launcher, view, info, sx, sy, symbols, logger);
            } else if (cx > 1) {
                XposedHelpers.callMethod(rm, "F", view);
            } else if (sx != 1 || sy != 1) {
                Object ws = XposedHelpers.callMethod(launcher, "getWorkspace");
                View v = (View) XposedHelpers.callMethod(ws, "getViewByItemId", XposedHelpers.getIntField(info, "id"));
                if (v == null) return;
                int ow = XposedHelpers.getIntField(rm, "b");
                int oh = XposedHelpers.getIntField(rm, "c");
                try {
                    XposedHelpers.setIntField(rm, "b", sx);
                    XposedHelpers.setIntField(rm, "c", sy);
                    XposedHelpers.callMethod(rm, "E", v);
                } finally {
                    XposedHelpers.setIntField(rm, "b", ow);
                    XposedHelpers.setIntField(rm, "c", oh);
                }
            }
        } catch (Throwable t) {
            logger.w("icon-resize: folder resize failed", t);
        }
    }

    private static void bigToBig(
            Activity launcher,
            View view,
            Object info,
            int sx,
            int sy,
            IconResizeSymbols symbols,
            ArcLogger logger
    ) {
        try {
            ViewGroup cell = (ViewGroup) view.getParent().getParent();
            int x = XposedHelpers.getIntField(info, "cellX");
            int y = XposedHelpers.getIntField(info, "cellY");
            XposedHelpers.callMethod(cell, "markCellsAsUnoccupiedForView", view);
            if (!Boolean.TRUE.equals(XposedHelpers.callMethod(cell, "isRegionVacant", x, y, sx, sy))) {
                XposedHelpers.callMethod(cell, "markCellsAsOccupiedForView", view);
                showOutOfSpace(launcher);
                return;
            }
            symbols.spanXField.setInt(info, sx);
            symbols.spanYField.setInt(info, sy);
            Object lp = view.getLayoutParams();
            XposedHelpers.setIntField(lp, "cellHSpan", sx);
            XposedHelpers.setIntField(lp, "cellVSpan", sy);
            XposedHelpers.callMethod(cell, "markCellsAsOccupiedForView", view);
            view.requestLayout();
            View box = (View) XposedHelpers.callMethod(view, "getBigFolderIconContainer");
            box.requestLayout();
            Object writer = XposedHelpers.callMethod(launcher, "getModelWriter");
            XposedHelpers.callMethod(
                    writer, "modifyItemInDatabase", info,
                    XposedHelpers.getIntField(info, "container"),
                    XposedHelpers.getIntField(info, "screenId"),
                    x, y, sx, sy
            );
            pop(view);
        } catch (Throwable t) {
            logger.w("icon-resize: bigToBig failed", t);
        }
    }

    private static void showOutOfSpace(Activity launcher) {
        int id = launcher.getResources().getIdentifier("out_of_space", "string", launcher.getPackageName());
        String fallback = "ru".equals(Locale.getDefault().getLanguage()) ? "Нет места" : "No room";
        Toast.makeText(launcher, id != 0 ? launcher.getString(id) : fallback, Toast.LENGTH_SHORT).show();
    }

    private static void pop(View v) {
        v.setScaleX(0.86f);
        v.setScaleY(0.86f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(380)
                .setInterpolator(new OvershootInterpolator(1.6f)).start();
    }
}
