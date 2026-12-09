package dev.novacain.arc.sidekey.player;

import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.util.List;
import java.util.Locale;

import dev.novacain.arc.sidekey.launcher.SideKeyAppReturnHooks;
import dev.novacain.arc.sidekey.logic.ArcOverlayStyle;
import dev.novacain.arc.sidekey.logic.ButtonMorph;
import dev.novacain.arc.sidekey.logic.SideKeyPlayerLayout;
import dev.novacain.arc.sidekey.logic.SideKeyStrings;
import dev.novacain.arc.sidekey.logic.SideKeySymbols;
import dev.novacain.arc.sidekey.logic.StickyMotion;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * Bounded top-centered Mini Player and Battery Pill window controller in SystemUI.
 * Uses pure monochrome styling (#0B0B0D / #0A0A0C, 28dp radius, 1dp #1F1F22 stroke) and
 * damped spring enter/exit motion with swipe, outside-tap, and auto-hide dismissal.
 */
public final class SideKeyPlayerController {
    private static final float PLAYER_WIDTH_DP = 280f;
    private static final float PLAYER_HEIGHT_DP = 168f;
    private static final float BATTERY_WIDTH_DP = 212f;
    private static final float BATTERY_HEIGHT_DP = 98f;
    private static final float EDGE_GAP_DP = 9f;

    private final Context context;
    private final Handler main;
    private final SymbolResolver resolver;
    private final ArcLogger logger;
    private final MediaSessionManager sessions;
    private final float d;

    private WindowManager windows;
    private WindowManager.LayoutParams params;
    private Display display;
    private SideKeyPlayerViewBuilder ui;
    private SideKeyPlayerTouchHandler touchHandler;

    private SideKeyConfig prefs;
    private int kind;
    private long duration;
    private MediaSession.Token seekingToken;
    private MediaController controller;
    private PlaybackState playback;
    private Intent batterySnapshot;
    private Bitmap artwork;
    private boolean batteryMode, batteryListening, listening, closing, dragging, moving, pinned;
    private float appearance;
    private long motionTime;

    private final StickyMotion entrance = new StickyMotion();
    private final StickyMotion offsetX = new StickyMotion();
    private final StickyMotion offsetY = new StickyMotion();

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) { safe(() -> readBattery(intent)); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionListener = list -> safe(() -> pick(list));
    private final MediaController.Callback mediaCallback = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata metadata) { safe(SideKeyPlayerController.this::read); }
        @Override public void onPlaybackStateChanged(PlaybackState state) { safe(() -> pick(sessions.getActiveSessions(null))); }
        @Override public void onSessionDestroyed() { safe(() -> pick(sessions.getActiveSessions(null))); }
    };
    private final Runnable timeout = () -> safe(SideKeyPlayerController.this::hide);
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (ui == null || closing || batteryMode) return;
            safe(SideKeyPlayerController.this::updatePosition);
            if (ui != null && !closing) main.postDelayed(this, 250L);
        }
    };
    private final Runnable motionFrame = new Runnable() {
        @Override public void run() {
            if (ui == null) { moving = false; return; }
            safe(() -> {
                long now = SystemClock.uptimeMillis();
                float dt = Math.max(0.001f, Math.min(0.032f, (now - motionTime) / 1000f));
                motionTime = now;
                float e = SideKeyConfig.elasticity(prefs.elasticity);
                boolean busy = entrance.stepPanel(dt, e)
                        | offsetX.step(dt, e)
                        | offsetY.step(dt, e);
                if (closing && entrance.value <= 0.005f) {
                    closeImmediately();
                    return;
                }
                appearance = ButtonMorph.springProgress(entrance.value);
                render();
                if (busy && ui != null) {
                    ui.card.postOnAnimation(this);
                } else {
                    moving = false;
                }
            });
        }
    };

    public SideKeyPlayerController(Context context, Handler main, SymbolResolver resolver, ArcLogger logger) {
        this.context = context;
        this.main = main;
        this.resolver = resolver;
        this.logger = logger;
        this.sessions = context.getSystemService(MediaSessionManager.class);
        this.d = context.getResources().getDisplayMetrics().density;
    }

    public boolean isShowing() { return ui != null && !closing; }
    public boolean show(int kind, SideKeyConfig prefs) { return showInternal(kind, prefs, false); }
    public boolean showBattery(int kind, SideKeyConfig prefs) { return showInternal(kind, prefs, true); }

    private boolean showInternal(int kind, SideKeyConfig prefs, boolean battery) {
        try {
            this.prefs = prefs;
            if (ui != null && batteryMode == battery) {
                if (closing) {
                    closing = false;
                    reveal(true);
                    main.post(tick);
                    arm();
                } else {
                    hide();
                }
                return true;
            }
            if (ui != null) closeImmediately();
            this.kind = kind;
            this.batteryMode = battery;
            int type = SideKeySymbols.resolveStatusBarSubPanelType(resolver);
            display = context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            Context wc = context.createDisplayContext(display).createWindowContext(type, null);
            windows = wc.getSystemService(WindowManager.class);
            params = new WindowManager.LayoutParams(
                    dp(battery ? BATTERY_WIDTH_DP : PLAYER_WIDTH_DP),
                    dp(battery ? BATTERY_HEIGHT_DP : PLAYER_HEIGHT_DP),
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT
            );
            SideKeySymbols.configureOverlay(resolver, params);
            params.gravity = Gravity.TOP | Gravity.LEFT;
            params.setFitInsetsTypes(0);
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            params.setTitle(batteryMode ? "arc battery" : "arc mini player");
            buildUi(wc);

            closing = pinned = false;
            appearance = 0f;
            entrance.snap(0f);
            offsetX.snap(0f);
            offsetY.snap(0f);
            render();
            windows.addView(ui.host, params);

            if (batteryMode) {
                Intent state = context.registerReceiver(batteryReceiver,
                        new IntentFilter(Intent.ACTION_BATTERY_CHANGED), null, main, Context.RECEIVER_NOT_EXPORTED);
                batteryListening = true;
                readBattery(state);
            } else if (sessions != null) {
                sessions.addOnActiveSessionsChangedListener(sessionListener, null, main);
                listening = true;
                pick(sessions.getActiveSessions(null));
            }
            reveal(true);
            main.post(tick);
            arm();
            return true;
        } catch (Throwable t) {
            logger.e("sidekey: mini player show failed", t);
            closeImmediately();
            return false;
        }
    }

    public void closeImmediately() {
        closing = true;
        main.removeCallbacks(timeout);
        main.removeCallbacks(tick);
        main.removeCallbacks(motionFrame);
        moving = false;
        if (touchHandler != null) touchHandler.cancelHold();
        if (ui != null) ui.card.removeCallbacks(motionFrame);
        try { if (listening && sessions != null) sessions.removeOnActiveSessionsChangedListener(sessionListener); } catch (Throwable ignored) {}
        listening = false;
        if (batteryListening) { try { context.unregisterReceiver(batteryReceiver); } catch (Throwable ignored) {} }
        batteryListening = false;
        batterySnapshot = null;
        try { if (controller != null) controller.unregisterCallback(mediaCallback); } catch (Throwable ignored) {}
        controller = null;
        playback = null;
        seekingToken = null;
        dragging = false;
        artwork = null;
        if (ui != null) {
            ui.title.animate().cancel();
            ui.artist.animate().cancel();
            if (ui.art != null) ui.art.setImageDrawable(null);
        }
        SideKeyPlayerDrawables.CardSurfaceHost old = ui != null ? ui.host : null;
        ui = null;
        touchHandler = null;
        try { if (old != null && windows != null && old.isAttachedToWindow()) windows.removeViewImmediate(old); } catch (Throwable ignored) {}
    }

    private void buildUi(Context wc) {
        touchHandler = new SideKeyPlayerTouchHandler(main, d, new SideKeyPlayerTouchHandler.Host() {
            @Override public void onTapCard() { safe(() -> ui.card.performClick()); }
            @Override public void onLongPressPin() { safe(() -> { pinned = !pinned; tactile(); read(); arm(); }); }
            @Override public void onSwipeTrack(int delta) { safe(() -> { if (!batteryMode) { control(delta); tactile(); } }); }
            @Override public void onExpandRequested(boolean exp) { /* Compact single-mode card */ }
            @Override public void onDismissRequested() { safe(SideKeyPlayerController.this::hide); }
            @Override public void onOutsideTouch() { safe(() -> { if (!pinned) hide(); }); }
            @Override public void onDragChanged(float ox, float oy) { offsetX.snap(ox); offsetY.snap(oy); render(); }
            @Override public void onDragReleased() { offsetX.target = 0f; offsetY.target = 0f; move(); }
            @Override public void onRearmTimeout() { arm(); }
            @Override public void onCancelTimeout() { main.removeCallbacks(timeout); }
            @Override public void onConfigChanged() { safe(SideKeyPlayerController.this::closeImmediately); }
            @Override public void onError(Throwable t) { logger.e("sidekey: player touch error", t); closeImmediately(); }
        });

        ui = new SideKeyPlayerViewBuilder(
                wc, d, batteryMode, touchHandler, this::playing,
                new SideKeyPlayerViewBuilder.Actions() {
                    @Override public void onCardClick() {
                        safe(() -> {
                            if (batteryMode) {
                                SideKeyPlayerBatteryBinder.openSettings(context);
                                hide();
                            } else {
                                arm();
                            }
                        });
                    }
                    @Override public void onArtClick() { safe(SideKeyPlayerController.this::handleArtClick); }
                    @Override public void onTransport(int delta) { control(delta); }
                    @Override public void onSeekStart() {
                        safe(() -> {
                            dragging = true;
                            seekingToken = controller == null ? null : controller.getSessionToken();
                            main.removeCallbacks(timeout);
                        });
                    }
                    @Override public void onSeekProgress(int p) {
                        safe(() -> {
                            if (ui != null && ui.elapsed != null) {
                                ui.elapsed.setText(formatTime((long) (duration * (p / 1000d))));
                            }
                        });
                    }
                    @Override public void onSeekStop(int p) {
                        safe(() -> {
                            if (controller != null && seekingToken != null
                                    && seekingToken.equals(controller.getSessionToken())
                                    && can(PlaybackState.ACTION_SEEK_TO)) {
                                controller.getTransportControls().seekTo((long) (duration * (p / 1000d)));
                            }
                            dragging = false;
                            seekingToken = null;
                            arm();
                        });
                    }
                    @Override public void onError(Throwable t) { closeImmediately(); }
                }
        );
    }

    private void handleArtClick() {
        KeyguardManager km = context.getSystemService(KeyguardManager.class);
        if (controller == null || (km != null && km.isKeyguardLocked())) return;
        PendingIntent activity = controller.getSessionActivity();
        if (activity != null) {
            try {
                ActivityOptions options = ActivityOptions.makeBasic();
                options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS);
                SideKeyAppReturnHooks.publish(context, controller, kind, logger);
                activity.send(context, 0, null, null, null, null, options.toBundle());
                hide();
            } catch (PendingIntent.CanceledException e) {
                logger.e("sidekey: PendingIntent canceled", e);
            }
        }
    }

    private void pick(List<MediaController> list) {
        if (ui == null || closing || batteryMode) return;
        MediaController best = null;
        if (list != null) {
            for (MediaController c : list) {
                PlaybackState state = c.getPlaybackState();
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING) { best = c; break; }
                if (best == null && c.getMetadata() != null) best = c;
            }
        }
        boolean same = best != null && controller != null && best.getSessionToken().equals(controller.getSessionToken());
        if (!same) {
            if (controller != null) controller.unregisterCallback(mediaCallback);
            controller = best;
            dragging = false;
            seekingToken = null;
            arm();
            if (controller != null) controller.registerCallback(mediaCallback, main);
        }
        SideKeyAppReturnHooks.publish(context, controller, kind, logger);
        read();
    }

    private void readBattery(Intent state) {
        if (!batteryMode || ui == null || closing) return;
        if (state != null) batterySnapshot = state;
        SideKeyPlayerBatteryBinder.bind(ui, batterySnapshot, pinned);
    }

    private void read() {
        if (ui == null || closing) return;
        if (batteryMode) { readBattery(batterySnapshot); return; }
        playback = controller == null ? null : controller.getPlaybackState();
        MediaMetadata md = controller == null ? null : controller.getMetadata();
        CharSequence name = md == null ? null : md.getDescription().getTitle();
        CharSequence who = md == null ? null : md.getDescription().getSubtitle();
        CharSequence displayTitle = TextUtils.isEmpty(name)
                ? (controller == null ? SideKeyStrings.t("No media", "Нет медиа") : SideKeyStrings.t("Unknown track", "Без названия"))
                : name;
        CharSequence displayArtist = TextUtils.isEmpty(who) ? SideKeyStrings.t("Mini Player", "Мини-плеер") : who;
        if (pinned) displayArtist = displayArtist + SideKeyStrings.t(" · Pinned", " · Закреплено");

        boolean changed = !TextUtils.equals(ui.title.getText(), displayTitle)
                || !TextUtils.equals(ui.artist.getText(), displayArtist);
        ui.title.setText(displayTitle);
        ui.artist.setText(displayArtist);

        Bitmap nextArt = md == null ? null : md.getDescription().getIconBitmap();
        if (nextArt != artwork) {
            artwork = nextArt;
            if (artwork != null && !artwork.isRecycled()) {
                ui.art.setImageBitmap(artwork);
                ui.host.setSurfaceColor(ArcOverlayStyle.surface(SideKeyPlayerPalette.tint(artwork)));
            } else {
                ui.art.setImageDrawable(ui.artPlaceholder);
                ui.host.setSurfaceColor(ArcOverlayStyle.PLAYER_SURFACE);
            }
        }
        duration = md == null ? 0L : Math.max(0L, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
        ui.previous.setEnabled(can(PlaybackState.ACTION_SKIP_TO_PREVIOUS));
        ui.next.setEnabled(can(PlaybackState.ACTION_SKIP_TO_NEXT));
        ui.play.setEnabled(can(PlaybackState.ACTION_PLAY_PAUSE | (playing() ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY)));
        ui.play.setContentDescription(playing() ? SideKeyStrings.t("Pause", "Пауза") : SideKeyStrings.t("Play", "Воспроизвести"));
        ui.progressBar.setEnabled(duration > 0L && can(PlaybackState.ACTION_SEEK_TO));
        if (dragging && !ui.progressBar.isEnabled()) { dragging = false; seekingToken = null; arm(); }
        ui.play.invalidate();
        updatePosition();
        if (changed) {
            ui.title.animate().cancel();
            ui.artist.animate().cancel();
            ui.title.setAlpha(0.65f);
            ui.artist.setAlpha(0.65f);
            ui.title.animate().alpha(1f).setDuration(160L).start();
            ui.artist.animate().alpha(1f).setDuration(160L).start();
        }
    }

    private void updatePosition() {
        if (dragging || ui == null || batteryMode) return;
        PlaybackState s = playback;
        long pos = s == null ? 0L : Math.max(0L, s.getPosition());
        if (s != null && playing() && s.getLastPositionUpdateTime() > 0L && Float.isFinite(s.getPlaybackSpeed())) {
            double now = pos + Math.max(0L, SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * (double) s.getPlaybackSpeed();
            pos = (long) Math.max(0d, Math.min(Long.MAX_VALUE, now));
        }
        if (duration > 0L) pos = Math.min(duration, pos);
        ui.progressBar.setProgress(duration > 0L ? (int) Math.min(1000L, pos * 1000d / duration) : 0);
        if (ui.elapsed != null) ui.elapsed.setText(formatTime(pos));
        if (ui.total != null) ui.total.setText(duration > 0L ? formatTime(duration) : "--:--");
    }

    private void render() {
        if (ui == null) return;
        WindowMetrics metrics = windows.getCurrentWindowMetrics();
        Insets safe = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        int screenW = metrics.getBounds().width();
        int screenH = metrics.getBounds().height();
        int rotation = display == null ? 0 : display.getRotation();
        int cardW = dp(batteryMode ? BATTERY_WIDTH_DP : PLAYER_WIDTH_DP);
        int cardH = dp(batteryMode ? BATTERY_HEIGHT_DP : PLAYER_HEIGHT_DP);

        SideKeyPlayerLayout.Bounds b = SideKeyPlayerLayout.place(
                prefs.right[kind], prefs.y[kind], rotation,
                screenW, screenH, cardW, cardH,
                safe.left, safe.top, safe.right, safe.bottom, dp(EDGE_GAP_DP)
        );
        ButtonMorph.Anchor anchor = ButtonMorph.anchor(prefs.right[kind], prefs.y[kind], rotation, screenW, screenH);
        if (touchHandler != null) touchHandler.setAnchorEdge(anchor.edge);
        float[] pivot = SideKeyPlayerLayout.sidePivot(anchor, b, dp(20f));

        float p = appearance;
        float clampedAlpha = ButtonMorph.unit(p);
        float scale = 0.82f + 0.18f * clampedAlpha;
        float edgeSlide = dp(18f) * (1f - p);
        float slideX = anchor.edge == 0 ? edgeSlide : anchor.edge == 2 ? -edgeSlide : 0f;
        float slideY = anchor.edge == 1 ? edgeSlide : anchor.edge == 3 ? -edgeSlide : 0f;

        int wx = Math.max(0, Math.min(screenW - b.width, b.x + Math.round(offsetX.value + slideX)));
        int wy = Math.max(0, Math.min(screenH - b.height, b.y + Math.round(offsetY.value + slideY)));
        int flags = (closing || clampedAlpha < 0.65f)
                ? params.flags | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                : params.flags & ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        boolean changed = params.x != wx || params.y != wy || params.width != b.width
                || params.height != b.height || params.flags != flags;
        params.x = wx;
        params.y = wy;
        params.width = b.width;
        params.height = b.height;
        params.flags = flags;
        if (changed && ui.host.isAttachedToWindow()) {
            windows.updateViewLayout(ui.host, params);
        }

        ui.host.setAlpha(clampedAlpha);
        ui.host.setTranslationX(0f);
        ui.host.setTranslationY(0f);
        ui.host.setPivotX(pivot[0]);
        ui.host.setPivotY(pivot[1]);
        ui.host.setScaleX(scale);
        ui.host.setScaleY(scale);
    }

    private void control(int action) {
        safe(() -> {
            if (controller == null) return;
            playback = controller.getPlaybackState();
            MediaController.TransportControls t = controller.getTransportControls();
            if (action < 0 && can(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) t.skipToPrevious();
            else if (action > 0 && can(PlaybackState.ACTION_SKIP_TO_NEXT)) t.skipToNext();
            else if (action == 0) {
                if (playing() && can(PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE)) t.pause();
                else if (!playing() && can(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PLAY_PAUSE)) t.play();
            }
            tactile();
            arm();
        });
    }

    private void reveal(boolean show) { entrance.target = show ? 1f : 0f; move(); }
    private void hide() { if (ui == null || closing) return; closing = true; main.removeCallbacks(timeout); main.removeCallbacks(tick); reveal(false); }
    private void arm() { main.removeCallbacks(timeout); if (ui != null && !closing && !pinned) main.postDelayed(timeout, batteryMode ? 4500L : 6500L); }
    private void move() { if (moving || ui == null) return; moving = true; motionTime = SystemClock.uptimeMillis(); ui.card.postOnAnimation(motionFrame); }
    private void tactile() { if (prefs != null && prefs.haptics && ui != null) ui.card.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
    private boolean playing() { return playback != null && playback.getState() == PlaybackState.STATE_PLAYING; }
    private boolean can(long action) { return playback != null && (playback.getActions() & action) != 0L; }
    private int dp(float v) { return Math.round(v * d); }

    static String formatTime(long millis) {
        long s = Math.max(0L, millis / 1000L);
        return String.format(Locale.US, "%02d:%02d", s / 60L, s % 60L);
    }

    private void safe(Runnable r) { try { r.run(); } catch (Throwable t) { logger.e("sidekey: player error", t); closeImmediately(); } }
}
