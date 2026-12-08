package dev.novacain.arc.depth.hooks;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;

import com.novacain.arc.bridge.XC_MethodHook;
import com.novacain.arc.bridge.XposedBridge;
import com.novacain.arc.bridge.XposedHelpers;
import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.PluginPrefs;

import java.io.ByteArrayOutputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import dev.novacain.arc.depth.logic.DepthGeometry;
import dev.novacain.arc.depth.prefs.DepthConfig;

/**
 * SystemUI hooks for {@code NTDepthEffectWallpaperController}.
 * Reads/writes cutout and clock snapshot PNGs strictly through {@link PluginPrefs} blob IPC.
 */
public final class DepthSystemUiHooks {
    private final PluginPrefs prefs;
    private final ArcLogger logger;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Handler bg;

    private volatile DepthConfig config;
    private WeakReference<Object> controller = new WeakReference<>(null);
    private WeakReference<View> clockView = new WeakReference<>(null);
    private final Rect lastClock = new Rect();
    private volatile String lastCutRequest;

    public DepthSystemUiHooks(PluginPrefs prefs, ArcLogger logger, DepthConfig initialConfig) {
        this.prefs = prefs;
        this.logger = logger;
        this.config = initialConfig;
        HandlerThread thread = new HandlerThread("arc-depth");
        thread.start();
        this.bg = new Handler(thread.getLooper());
        this.lastCutRequest = prefs.getString(DepthConfig.KEY_CUT_REQUEST, null);
    }

    public void install(ClassLoader cl) {
        Class<?> cls = XposedHelpers.findClassIfExists("com.nothing.wallpaper.NTDepthEffectWallpaperController", cl);
        if (cls == null) {
            logger.w("NTDepthEffectWallpaperController not found — depth hooks skipped", null);
            return;
        }
        XposedBridge.hookAllMethods(cls, "setFinalDepthEffectWallpaper", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                controller = new WeakReference<>(param.thisObject);
                if (param.args.length < 1 || !(param.args[0] instanceof Bitmap)) return;
                DepthConfig d = config;
                if (!d.enabled) return;
                try {
                    Bitmap clipped = clip(param.thisObject, (Bitmap) param.args[0], d.cover);
                    if (clipped != null) param.args[0] = clipped;
                } catch (Throwable t) {
                    logger.e("depth clip failed", t);
                }
            }
        });
        XposedBridge.hookAllConstructors(cls, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                controller = new WeakReference<>(param.thisObject);
            }
        });
        logger.i("depth hooks installed in SystemUI");
    }

    public void onPrefsChanged(String key, PluginPrefs updatedPrefs, Context hostContext) {
        if (DepthConfig.KEY_CUT_REQUEST.equals(key)) {
            handleCutRequest(updatedPrefs, hostContext);
            return;
        }
        this.config = DepthConfig.fromPrefs(updatedPrefs);
        refresh();
        if (key == null) {
            handleCutRequest(updatedPrefs, hostContext);
        }
    }

    private void handleCutRequest(PluginPrefs updatedPrefs, Context hostContext) {
        String req = updatedPrefs.getString(DepthConfig.KEY_CUT_REQUEST, null);
        if (req == null || req.equals(lastCutRequest) || req.indexOf(':') < 0) return;
        lastCutRequest = req;
        int sep = req.indexOf(':');
        String what = req.substring(0, sep);
        String tag = req.substring(sep + 1);
        bg.post(() -> {
            String result;
            try {
                result = executeCutout(hostContext, what);
            } catch (Throwable t) {
                Throwable cause = t.getCause() != null ? t.getCause() : t;
                result = cause.getClass().getSimpleName() + (cause.getMessage() != null ? " " + cause.getMessage() : "");
                logger.e("custom depth mask failed", t);
            }
            updatedPrefs.putString(DepthConfig.KEY_CUT_REQUEST, null);
            updatedPrefs.putString(DepthConfig.KEY_CUT_DONE, tag + ":" + result);
        });
    }

    private String executeCutout(Context ctx, String what) throws Exception {
        WallpaperManager wm = WallpaperManager.getInstance(ctx);
        int user = Process.myUserHandle().hashCode();
        if ("shot".equals(what)) return captureClockShot();
        if ("clear".equals(what)) {
            wm.getClass().getMethod("clearDepthEffectWallpaper", int.class).invoke(wm, user);
            Settings.Secure.putInt(ctx.getContentResolver(), "depth_effect_state", 0);
            return "ok";
        }
        int wallpaperId = Integer.parseInt(what);
        byte[] blob = prefs.readBlob(DepthConfig.BLOB_DEPTH_CUTOUT);
        Bitmap cut = blob != null ? BitmapFactory.decodeByteArray(blob, 0, blob.length) : null;
        if (cut == null) return "no cut-out";
        Method set = wm.getClass().getMethod(
                "setDepthEffectWallpaperWithWallpaperType",
                Bitmap.class, boolean.class, int.class, int.class, int.class
        );
        int depthId = (Integer) set.invoke(wm, cut, true, user, WallpaperManager.FLAG_LOCK, wallpaperId);
        Settings.Secure.putInt(ctx.getContentResolver(), "depth_effect_state", depthId != 0 ? 1 : 0);
        return depthId != 0 ? "ok" : "the system didn't accept the cut-out";
    }

    private String captureClockShot() throws Exception {
        Object ctl = controller.get();
        if (ctl == null) return "clock not found";
        final Object[] out = new Object[2];
        CountDownLatch done = new CountDownLatch(1);
        main.post(() -> {
            try {
                View v = findClock(ctl);
                Rect r = v != null ? screenRect(v) : null;
                if (r != null) {
                    Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
                    v.draw(new Canvas(b));
                    out[0] = b;
                    out[1] = r;
                }
            } catch (Throwable t) {
                logger.e("clock snapshot failed", t);
            } finally {
                done.countDown();
            }
        });
        if (!done.await(3, TimeUnit.SECONDS) || out[0] == null) return "clock not found";
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ((Bitmap) out[0]).compress(Bitmap.CompressFormat.PNG, 100, png);
        Rect r = (Rect) out[1];
        if (!prefs.writeBlob(DepthConfig.BLOB_CLOCK_SHOT, png.toByteArray())) {
            return "blob write failed";
        }
        prefs.putString(DepthConfig.KEY_CLOCK_SHOT_RECT, r.left + "," + r.top + "," + r.right + "," + r.bottom);
        return "ok";
    }

    private View findClock(Object ctl) {
        View v = clockView.get();
        if (v != null && v.isAttachedToWindow()) return v;
        try {
            Object wc = XposedHelpers.getObjectField(ctl, "notificationShadeWindowController");
            ViewGroup root = (ViewGroup) XposedHelpers.callMethod(wc, "getWindowRootView");
            if (root == null) return null;
            int id = root.getResources().getIdentifier("lockscreen_clock_view", "id", root.getContext().getPackageName());
            v = id != 0 ? root.findViewById(id) : null;
            if (v != null) {
                clockView = new WeakReference<>(v);
                v.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
                    Rect now = screenRect(view);
                    if (now != null && !now.equals(lastClock)) main.postDelayed(this::refresh, 250L);
                });
            }
            return v;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Rect screenRect(View v) {
        if (v.getWidth() <= 0 || v.getHeight() <= 0) return null;
        List<DepthGeometry.ViewLayoutNode> chain = new ArrayList<>();
        View cur = v;
        while (true) {
            chain.add(new DepthGeometry.ViewLayoutNode(cur.getLeft(), cur.getTop(), cur.getScrollX(), cur.getScrollY()));
            if (!(cur.getParent() instanceof View)) break;
            cur = (View) cur.getParent();
        }
        int[] win = new int[2];
        cur.getLocationOnScreen(win);
        DepthGeometry.RectBounds bounds = DepthGeometry.computeLayoutRectWithoutTranslation(
                v.getWidth(), v.getHeight(), chain, win[0], win[1], cur.getTranslationX(), cur.getTranslationY()
        );
        return bounds == null ? null : new Rect(bounds.left, bounds.top, bounds.right, bounds.bottom);
    }

    private Bitmap clip(Object ctl, Bitmap src, float cover) {
        View clock = findClock(ctl);
        Rect r = clock != null ? screenRect(clock) : null;
        if (r == null) return null;
        lastClock.set(r);
        Point pos = (Point) XposedHelpers.callMethod(ctl, "getDepthEffectWallpaperPosition", src);
        DepthGeometry.ClipRegion region = DepthGeometry.computeClip(
                new DepthGeometry.RectBounds(r.left, r.top, r.right, r.bottom), pos.x, pos.y, cover
        );
        Bitmap out = src.copy(Bitmap.Config.ARGB_8888, true);
        Canvas cv = new Canvas(out);
        Paint erase = new Paint(Paint.ANTI_ALIAS_FLAG);
        erase.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        erase.setShader(new LinearGradient(0, region.featherTop, 0, region.lineY, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
        cv.drawRect(region.left, region.eraseTop, region.right, region.lineY, erase);
        logger.d("depth clip: clock=" + r + ", cover=" + Math.round(cover * 100) + "%");
        return out;
    }

    private void refresh() {
        Object c = controller.get();
        if (c == null) return;
        bg.post(() -> {
            try {
                XposedHelpers.callMethod(c, "updateDepthEffectWallpaper");
            } catch (Throwable t) {
                logger.w("depth update failed", t);
            }
        });
    }
}
