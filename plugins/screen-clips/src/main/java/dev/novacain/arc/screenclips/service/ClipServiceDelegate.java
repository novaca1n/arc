package dev.novacain.arc.screenclips.service;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.novacain.arc.sdk.PluginAssets;
import com.novacain.arc.sdk.components.PluginAssetsAware;
import com.novacain.arc.sdk.components.PluginServiceDelegate;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.novacain.arc.screenclips.logic.ClipStrings;
import dev.novacain.arc.screenclips.ui.ClipCard;
import dev.novacain.arc.screenclips.ui.SelectionView;

/**
 * Service delegate hosted by `PluginServiceProxy` with `mediaProjection|specialUse` foreground types.
 */
public final class ClipServiceDelegate implements PluginServiceDelegate, PluginAssetsAware {
    public static final String EXTRA_CONSENT = "capture-consent";
    private static final String ACTION_CLOSE = "dev.novacain.arc.screenclips.CLOSE";
    private static final String CHANNEL_ID = "screen-clips";
    private static final int NOTICE_ID = 4201;

    private final ExecutorService clipboardWorker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (host != null) host.stopSelf();
        }
    };

    private PluginAssets assets;
    private ClipStrings strings;
    private Service host;
    private WindowManager windows;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private View overlay;
    private ClipCard card;
    private Bitmap frame;
    private Bitmap clip;

    @Override
    public void attachAssets(PluginAssets assets) {
        this.assets = assets;
    }

    @Override
    public void onCreate(Service host) {
        this.host = host;
        this.strings = ClipStrings.load(assets, Locale.getDefault());
        this.windows = host.getSystemService(WindowManager.class);
        host.registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED);
        NotificationManager nm = host.getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL_ID, strings.get("channels"), NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override
    public int onStartCommand(Service host, Intent intent, int flags, int startId) {
        if (intent == null || ACTION_CLOSE.equals(intent.getAction())) {
            host.stopSelf();
            return Service.START_NOT_STICKY;
        }
        try {
            host.startForeground(
                    NOTICE_ID,
                    buildNotification(host, strings.get("capturing")),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            );
            Intent consent = intent.getParcelableExtra(EXTRA_CONSENT, Intent.class);
            if (consent == null || !Settings.canDrawOverlays(host)) {
                host.stopSelf();
                return Service.START_NOT_STICKY;
            }
            endCapture();
            clearOverlay();
            MediaProjectionManager mpm = host.getSystemService(MediaProjectionManager.class);
            if (mpm == null) {
                failCapture();
                return Service.START_NOT_STICKY;
            }
            projection = mpm.getMediaProjection(Activity.RESULT_OK, consent);
            MediaProjection session = projection;
            if (session == null) {
                failCapture();
                return Service.START_NOT_STICKY;
            }
            session.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    if (projection == session) host.stopSelf();
                }
            }, main);
            main.postDelayed(() -> {
                if (projection == session) beginCapture();
            }, 420L);
            main.postDelayed(() -> {
                if (projection == session) failCapture();
            }, 4000L);
        } catch (RuntimeException failure) {
            failCapture();
        }
        return Service.START_NOT_STICKY;
    }

    private Notification buildNotification(Service host, String title) {
        Intent closeIntent = new Intent(host, host.getClass()).setAction(ACTION_CLOSE);
        PendingIntent closePending = PendingIntent.getService(
                host, 0, closeIntent, PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(host, CHANNEL_ID)
                .setContentTitle(title)
                .setSmallIcon(android.R.drawable.ic_menu_crop)
                .setOngoing(true)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(new Notification.Action.Builder(null, strings.get("close"), closePending).build())
                .build();
    }

    private void beginCapture() {
        try {
            Rect bounds = windows.getMaximumWindowMetrics().getBounds();
            int width = bounds.width();
            int height = bounds.height();
            reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
            reader.setOnImageAvailableListener(this::readFrame, main);
            display = projection.createVirtualDisplay(
                    "Screen Clips",
                    width,
                    height,
                    host.getResources().getDisplayMetrics().densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.getSurface(),
                    null,
                    main
            );
        } catch (RuntimeException failure) {
            failCapture();
        }
    }

    private void readFrame(ImageReader source) {
        if (reader != source) return;
        try {
            try (Image image = source.acquireLatestImage()) {
                if (image == null) return;
                Image.Plane plane = image.getPlanes()[0];
                int strideWidth = plane.getRowStride() / plane.getPixelStride();
                Bitmap padded = Bitmap.createBitmap(strideWidth, image.getHeight(), Bitmap.Config.ARGB_8888);
                ByteBuffer pixels = plane.getBuffer();
                if (pixels.remaining() < padded.getByteCount()) {
                    ByteBuffer complete = ByteBuffer.allocateDirect(padded.getByteCount());
                    complete.put(pixels).rewind();
                    pixels = complete;
                }
                padded.copyPixelsFromBuffer(pixels);
                frame = Bitmap.createBitmap(padded, 0, 0, image.getWidth(), image.getHeight());
                if (frame != padded) padded.recycle();
            }
            endCapture();
            host.startForeground(
                    NOTICE_ID,
                    buildNotification(host, strings.get("capturing")),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            );
            showSelection();
        } catch (RuntimeException failure) {
            failCapture();
        }
    }

    private static WindowManager.LayoutParams overlayParams(int width, int height) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                width, height,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        params.setFitInsetsTypes(0);
        return params;
    }

    private void showSelection() {
        FrameLayout root = new FrameLayout(host);
        root.addView(new SelectionView(host, frame, strings, this::pin), new FrameLayout.LayoutParams(-1, -1));
        TextView hint = ClipCard.selectionHint(host, strings);
        FrameLayout.LayoutParams top = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        top.topMargin = ClipCard.dp(host, 56);
        root.addView(hint, top);
        Button cancel = ClipCard.actionButton(host, strings.get("cancel"), true);
        cancel.setOnClickListener(view -> host.stopSelf());
        FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bottom.bottomMargin = ClipCard.dp(host, 48);
        root.addView(cancel, bottom);
        windows.addView(root, overlayParams(-1, -1));
        overlay = root;
    }

    private void pin(Rect region) {
        try {
            Bitmap cropped = Bitmap.createBitmap(frame, region.left, region.top, region.width(), region.height());
            if (cropped == frame) frame = null;
            clearOverlay();
            clip = cropped;
            WindowManager.LayoutParams params = overlayParams(-2, -2);
            card = new ClipCard(host, windows, params, clip, strings, this::copy, () -> host.stopSelf());
            card.show(region.exactCenterX(), region.exactCenterY());
            overlay = card;
            host.startForeground(
                    NOTICE_ID,
                    buildNotification(host, strings.get("clip_label")),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            );
        } catch (RuntimeException failure) {
            failCapture();
        }
    }

    private void copy() {
        Bitmap snapshot = clip;
        if (snapshot != null) clipboardWorker.execute(() -> copyImage(snapshot));
    }

    private void copyImage(Bitmap snapshot) {
        Uri uri = null;
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, "arc-clip-" + UUID.randomUUID() + ".png");
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ArcClips");
            cv.put(MediaStore.Images.Media.IS_PENDING, 1);

            uri = host.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new IOException("MediaStore insert returned null");

            try (OutputStream out = host.getContentResolver().openOutputStream(uri)) {
                if (out == null || !snapshot.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw new IOException("PNG compress failed");
                }
            }

            ContentValues done = new ContentValues();
            done.put(MediaStore.Images.Media.IS_PENDING, 0);
            host.getContentResolver().update(uri, done, null, null);

            ClipData data = ClipData.newUri(host.getContentResolver(), strings.get("clip_label"), uri);
            if (isCopySensitiveEnabled()) {
                PersistableBundle extras = new PersistableBundle();
                extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                data.getDescription().setExtras(extras);
            }
            ClipboardManager cm = host.getSystemService(ClipboardManager.class);
            if (cm != null) {
                cm.setPrimaryClip(data);
                main.post(() -> Toast.makeText(host, strings.get("copied"), Toast.LENGTH_SHORT).show());
            }
        } catch (IOException | RuntimeException failure) {
            if (uri != null) {
                try {
                    host.getContentResolver().delete(uri, null, null);
                } catch (Throwable ignored) {
                }
            }
            main.post(() -> Toast.makeText(host, strings.get("copy_failed"), Toast.LENGTH_SHORT).show());
        }
    }

    private boolean isCopySensitiveEnabled() {
        if (host == null) return true;
        Uri uri = Uri.parse("content://com.novacain.arc.prefs/prefs/dev.novacain.arc.screen-clips");
        try (android.database.Cursor c = host.getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String json = c.getString(0);
                if (json != null && !json.isEmpty()) {
                    return new org.json.JSONObject(json).optBoolean("copy_sensitive", true);
                }
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    private void failCapture() {
        if (host != null && strings != null) {
            Toast.makeText(host, strings.get("capture_failed"), Toast.LENGTH_SHORT).show();
            host.stopSelf();
        }
    }

    private void endCapture() {
        MediaProjection session = projection;
        projection = null;
        if (display != null) {
            display.release();
            display = null;
        }
        if (reader != null) {
            reader.close();
            reader = null;
        }
        if (session != null) {
            session.stop();
        }
    }

    private void clearOverlay() {
        if (overlay != null && windows != null) {
            windows.removeViewImmediate(overlay);
            overlay = null;
        }
        card = null;
        frame = null;
        clip = null;
    }

    @Override
    public void onConfigurationChanged(Service host, Configuration newConfig) {
        if (card != null) card.fitScreen();
        else host.stopSelf();
    }

    @Override
    public void onDestroy(Service host) {
        main.removeCallbacksAndMessages(null);
        clipboardWorker.shutdown();
        endCapture();
        clearOverlay();
        try {
            host.unregisterReceiver(screenOff);
        } catch (IllegalArgumentException ignored) {
        }
        host.stopForeground(Service.STOP_FOREGROUND_REMOVE);
    }
}
