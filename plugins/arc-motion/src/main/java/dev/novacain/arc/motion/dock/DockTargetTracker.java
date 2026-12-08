package dev.novacain.arc.motion.dock;

import android.app.TaskInfo;
import android.appwidget.AppWidgetHostView;
import android.content.ComponentName;
import android.os.Process;
import android.view.Display;
import android.view.SurfaceControl;
import android.view.View;

import com.novacain.arc.bridge.XposedHelpers;

import java.lang.ref.WeakReference;

import dev.novacain.arc.motion.symbols.MotionSymbols;

/**
 * Resolves and matches Launcher workspace/dock items, widgets, and remote transition targets.
 */
public final class DockTargetTracker {
    public static final String CLOCK_APP = "com.google.android.deskclock";
    private final MotionSymbols symbols;
    private WeakReference<View> clockWidget = new WeakReference<>(null);
    private int clockTask = -1;
    private Class<?> nothingWidgetType;
    private boolean widgetTypeResolved;

    public DockTargetTracker(MotionSymbols symbols) {
        this.symbols = symbols;
    }

    public void rememberClockWidget(View icon, int taskId) {
        clockWidget = new WeakReference<>(icon);
        clockTask = taskId;
    }

    public View clockWidget() {
        return clockWidget.get();
    }

    public int clockTask() {
        return clockTask;
    }

    public boolean isWidgetView(View icon, ClassLoader loader) {
        if (icon instanceof AppWidgetHostView) return true;
        if (!widgetTypeResolved) {
            widgetTypeResolved = true;
            nothingWidgetType = symbols.resolveClass(MotionSymbols.NOTHING_WIDGET, loader);
        }
        return nothingWidgetType != null && nothingWidgetType.isInstance(icon);
    }

    public static String sourcePackage(Object item) {
        return item != null && XposedHelpers.callMethod(item, "getTargetComponent") instanceof ComponentName component
                ? component.getPackageName() : null;
    }

    public static boolean isWorkspace(Object item) {
        return item != null && XposedHelpers.getIntField(item, "container") == -100;
    }

    public static boolean isHomeItem(Object item) {
        return item != null && (isWorkspace(item) || Boolean.TRUE.equals(XposedHelpers.callMethod(item, "isInHotseat")));
    }

    public static boolean isClockWidget(Object item) {
        return "com.nothing.hearthstone".equals(sourcePackage(item)) && isWorkspace(item);
    }

    public static String launchPackage(Object item) {
        return isClockWidget(item) ? CLOCK_APP : sourcePackage(item);
    }

    public static Object probeTarget(Object[] targets, int mode, String expectedPackage) {
        if (expectedPackage == null || targets == null) return null;
        Object match = null;
        for (Object target : targets) {
            if (target == null || XposedHelpers.getIntField(target, "mode") != mode
                    || !expectedPackage.equals(probeTargetPackage(target))) continue;
            if (match != null) return null;
            match = target;
        }
        return match;
    }

    public static String probeTargetPackage(Object target) {
        if (target == null || !(XposedHelpers.getObjectField(target, "taskInfo") instanceof TaskInfo task)) {
            return null;
        }
        if (XposedHelpers.getBooleanField(target, "isTranslucent")) return null;
        return probeTaskPackage(task);
    }

    public static String probeTaskPackage(TaskInfo task) {
        ComponentName top = task.topActivity != null ? task.topActivity : task.baseActivity;
        if (top == null || task.baseActivity == null
                || !top.getPackageName().equals(task.baseActivity.getPackageName())
                || XposedHelpers.getIntField(task, "displayId") != Display.DEFAULT_DISPLAY
                || !Integer.valueOf(1).equals(XposedHelpers.callMethod(task, "getWindowingMode"))
                || !Integer.valueOf(1).equals(XposedHelpers.callMethod(task, "getActivityType"))) {
            return null;
        }
        Object launcherUser = XposedHelpers.callMethod(Process.myUserHandle(), "getIdentifier");
        return Integer.valueOf(XposedHelpers.getIntField(task, "userId")).equals(launcherUser)
                ? top.getPackageName() : null;
    }

    public static SurfaceControl leash(Object target) {
        return target == null ? null : (SurfaceControl) XposedHelpers.getObjectField(target, "leash");
    }
}
