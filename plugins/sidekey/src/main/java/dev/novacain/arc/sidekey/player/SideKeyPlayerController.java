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
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.novacain.arc.sdk.ArcLogger;
import com.novacain.arc.sdk.services.SymbolResolver;

import java.util.List;

import dev.novacain.arc.sidekey.launcher.SideKeyAppReturnHooks;
import dev.novacain.arc.sidekey.logic.ArcOverlayStyle;
import dev.novacain.arc.sidekey.logic.ButtonMorph;
import dev.novacain.arc.sidekey.logic.SideKeyPlayerLayout;
import dev.novacain.arc.sidekey.logic.SideKeyStrings;
import dev.novacain.arc.sidekey.logic.SideKeySymbols;
import dev.novacain.arc.sidekey.logic.StickyMotion;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * Bounded mini-player / battery activity window controller in SystemUI.
 * Window bounds are strictly clamped to card + button corridor (never fullscreen touchable).
 */
public final class SideKeyPlayerController {
    private final Context context;
    private final Handler main;
    private final SymbolResolver resolver;
    private final ArcLogger logger;
    private final MediaSessionManager sessions;
    private final float d;
    private final int accent, surface, foreground, secondary, onAccent;

    private WindowManager windows;
    private WindowManager.LayoutParams params;
    private Display display;
    private SideKeyPlayerViewBuilder ui;
    private SideKeyPlayerTouchHandler touchHandler;

    private SideKeyConfig prefs;
    private int kind;
    private long duration;
    private MediaSession.Token preferredToken;
    private MediaSession.Token seekingToken;
    private MediaController controller;
    private PlaybackState playback;
    private Intent batterySnapshot;
    private Bitmap artwork;
    private boolean choosingSource, batteryMode, batteryListening, listening, expanded, closing, dragging, moving, pinned;
    private float expansion, appearance;
    private float lastExpansion = Float.NaN;
    private long motionTime;

    private final StickyMotion entrance = new StickyMotion();
    private final StickyMotion opening = new StickyMotion();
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
            safe(() -> { updatePosition(); ui.wave.invalidate(); });
            if (ui != null && !closing) main.postDelayed(this, expanded ? 250L : 100L);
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
                boolean busy = entrance.stepPanel(dt, e) | opening.stepPanel(dt, e)
                        | offsetX.step(dt, e) | offsetY.step(dt, e);
                if (closing && entrance.value <= 0f) { closeImmediately(); return; }
                appearance = ButtonMorph.springProgress(entrance.value);
                expansion = ButtonMorph.unit(opening.value);
                render();
                if (busy && ui != null) ui.card.postOnAnimation(this); else moving = false;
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
        this.accent = context.getColor(android.R.color.system_accent1_200);
        this.onAccent = context.getColor(android.R.color.system_accent1_900);
        this.surface = ArcOverlayStyle.surface(accent);
        this.foreground = context.getColor(android.R.color.system_neutral1_50);
        this.secondary = context.getColor(android.R.color.system_neutral2_200);
    }

    public boolean isShowing() { return ui != null && !closing; }
    public boolean show(int kind, SideKeyConfig prefs) { return showInternal(kind, prefs, false); }
    public boolean showBattery(int kind, SideKeyConfig prefs) { return showInternal(kind, prefs, true); }

    private boolean showInternal(int kind, SideKeyConfig prefs, boolean battery) {
        try {
            this.prefs = prefs;
            if (ui != null && this.kind == kind && batteryMode == battery) {
                if (closing) { closing = false; reveal(true); main.post(tick); arm(); }
                else expand(!expanded);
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
                    dp(96f), dp(118f), type,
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
            preferredToken = null; choosingSource = false;
            expanded = closing = pinned = false; expansion = 0f; appearance = 0f;
            entrance.snap(0f); opening.snap(0f); offsetX.snap(0f); offsetY.snap(0f);
            lastExpansion = Float.NaN;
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
        main.removeCallbacks(timeout); main.removeCallbacks(tick); main.removeCallbacks(motionFrame);
        moving = false;
        if (touchHandler != null) touchHandler.cancelHold();
        if (ui != null) ui.card.removeCallbacks(motionFrame);
        try { if (listening && sessions != null) sessions.removeOnActiveSessionsChangedListener(sessionListener); } catch (Throwable ignored) {}
        listening = false;
        if (batteryListening) { try { context.unregisterReceiver(batteryReceiver); } catch (Throwable ignored) {} }
        batteryListening = false; batterySnapshot = null;
        try { if (controller != null) controller.unregisterCallback(mediaCallback); } catch (Throwable ignored) {}
        controller = null; playback = null; seekingToken = null; dragging = false; artwork = null;
        if (ui != null) {
            ui.title.animate().cancel(); ui.artist.animate().cancel(); ui.sourceScroll.animate().cancel();
            ui.art.setImageDrawable(null);
        }
        SideKeyPlayerDrawables.MorphHost old = ui != null ? ui.host : null;
        ui = null; touchHandler = null;
        try { if (old != null && windows != null && old.isAttachedToWindow()) windows.removeViewImmediate(old); } catch (Throwable ignored) {}
    }

    private void buildUi(Context wc) {
        touchHandler = new SideKeyPlayerTouchHandler(main, d, new SideKeyPlayerTouchHandler.Host() {
            @Override public void onTapCard() { safe(() -> ui.card.performClick()); }
            @Override public void onLongPressPin() { safe(() -> { pinned = !pinned; tactile(); read(); arm(); }); }
            @Override public void onSwipeTrack(int delta) { safe(() -> { control(delta); tactile(); }); }
            @Override public void onExpandRequested(boolean exp) { safe(() -> expand(exp)); }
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
                wc, d, batteryMode, accent, onAccent, accent, foreground, secondary,
                touchHandler, this::playing, () -> !expanded && !closing,
                new SideKeyPlayerViewBuilder.Actions() {
                    @Override public void onToggleExpand() { safe(() -> expand(!expanded)); }
                    @Override public void onArtClick() { safe(SideKeyPlayerController.this::handleArtClick); }
                    @Override public void onClose() { hide(); }
                    @Override public void onTransport(int delta) { control(delta); }
                    @Override public void onSourceButtonClick() { safe(() -> { if (batteryMode) openBatterySettings(); else chooseSources(!choosingSource); }); }
                    @Override public void onSeekStart() { safe(() -> { dragging = true; seekingToken = controller == null ? null : controller.getSessionToken(); main.removeCallbacks(timeout); }); }
                    @Override public void onSeekProgress(int p) { safe(() -> ui.elapsed.setText(formatTime((long) (duration * (p / 1000d))))); }
                    @Override public void onSeekStop(int p) {
                        safe(() -> {
                            if (controller != null && seekingToken != null && seekingToken.equals(controller.getSessionToken()) && can(PlaybackState.ACTION_SEEK_TO)) {
                                controller.getTransportControls().seekTo((long) (duration * (p / 1000d)));
                            }
                            dragging = false; seekingToken = null; arm();
                        });
                    }
                    @Override public void onError(Throwable t) { closeImmediately(); }
                }
        );
    }

    private void handleArtClick() {
        if (!expanded) { expand(true); return; }
        if (batteryMode) { openBatterySettings(); return; }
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

    private void openBatterySettings() {
        SideKeyPlayerBatteryBinder.openSettings(context);
        hide();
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
            if (preferredToken != null) {
                boolean found = false;
                for (MediaController c : list) {
                    if (preferredToken.equals(c.getSessionToken())) { best = c; found = true; break; }
                }
                if (!found) preferredToken = null;
            }
        }
        boolean same = best != null && controller != null && best.getSessionToken().equals(controller.getSessionToken());
        if (!same) {
            if (controller != null) controller.unregisterCallback(mediaCallback);
            controller = best; dragging = false; seekingToken = null; arm();
            if (controller != null) controller.registerCallback(mediaCallback, main);
        }
        SideKeyAppReturnHooks.publish(context, controller, kind, logger);
        read();
    }

    private void readBattery(Intent state) {
        if (!batteryMode || ui == null || closing) return;
        if (state != null) batterySnapshot = state;
        SideKeyPlayerBatteryBinder.bind(context, ui, batterySnapshot, accent, pinned);
    }

    private void chooseSources(boolean show) {
        choosingSource = show;
        for (int i = 0; i < 3; i++) ui.details.getChildAt(i).setVisibility(show ? View.GONE : View.VISIBLE);
        ui.sourceScroll.setVisibility(show ? View.VISIBLE : View.GONE);
        ui.sourceButton.setText(show ? SideKeyStrings.t("Back to controls", "К управлению")
                : SideKeyStrings.t("Media sources", "Источники музыки"));
        if (show && sessions != null) {
            ui.populateSources(
                    context,
                    sessions.getActiveSessions(null),
                    controller == null ? null : controller.getSessionToken(),
                    d, foreground, secondary, surface, onAccent,
                    token -> safe(() -> {
                        preferredToken = token;
                        pick(sessions.getActiveSessions(null));
                        chooseSources(false);
                        tactile();
                    })
            );
        }
        ui.sourceScroll.setAlpha(0f);
        ui.sourceScroll.animate().alpha(1f).setDuration(180L).start();
        arm();
    }

    private void read() {
        if (ui == null || closing) return;
        if (batteryMode) { readBattery(batterySnapshot); return; }
        playback = controller == null ? null : controller.getPlaybackState();
        MediaMetadata md = controller == null ? null : controller.getMetadata();
        CharSequence name = md == null ? null : md.getDescription().getTitle();
        CharSequence who = md == null ? null : md.getDescription().getSubtitle();
        CharSequence displayTitle = TextUtils.isEmpty(name)
                ? (controller == null ? SideKeyStrings.t("No media", "Нет музыки") : SideKeyStrings.t("Unknown track", "Без названия"))
                : name;
        CharSequence displayArtist = TextUtils.isEmpty(who) ? SideKeyStrings.t("Mini player", "Мини-плеер") : who;
        if (pinned) displayArtist = displayArtist + SideKeyStrings.t(" · Pinned", " · Закреплён");
        boolean changed = !TextUtils.equals(ui.title.getText(), displayTitle) || !TextUtils.equals(ui.artist.getText(), displayArtist);
        ui.title.setText(displayTitle);
        ui.artist.setText(displayArtist);
        Bitmap nextArt = md == null ? null : md.getDescription().getIconBitmap();
        if (nextArt != artwork) {
            artwork = nextArt;
            ui.art.setImageBitmap(artwork);
            ui.host.setTint(SideKeyPlayerPalette.tint(artwork, accent));
        }
        duration = md == null ? 0L : Math.max(0L, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
        ui.previous.setEnabled(can(PlaybackState.ACTION_SKIP_TO_PREVIOUS));
        ui.next.setEnabled(can(PlaybackState.ACTION_SKIP_TO_NEXT));
        ui.play.setEnabled(can(PlaybackState.ACTION_PLAY_PAUSE | (playing() ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY)));
        ui.play.setContentDescription(playing() ? SideKeyStrings.t("Pause", "Пауза") : SideKeyStrings.t("Play", "Воспроизвести"));
        ui.seek.setEnabled(duration > 0L && can(PlaybackState.ACTION_SEEK_TO));
        if (dragging && !ui.seek.isEnabled()) { dragging = false; seekingToken = null; arm(); }
        ui.play.invalidate();
        ui.wave.invalidate();
        updatePosition();
        if (changed) {
            ui.title.animate().cancel(); ui.artist.animate().cancel();
            ui.title.setAlpha(0.6f); ui.artist.setAlpha(0.6f);
            ui.title.animate().alpha(1f).setDuration(180L).start();
            ui.artist.animate().alpha(1f).setDuration(180L).start();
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
        ui.seek.setProgress(duration > 0L ? (int) Math.min(1000L, pos * 1000d / duration) : 0);
        ui.elapsed.setText(formatTime(pos));
        ui.total.setText(duration > 0L ? formatTime(duration) : "—");
    }

    private void applyBounds() {
        WindowMetrics metrics = windows.getCurrentWindowMetrics();
        Insets safe = metrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        int rotation = display == null ? 0 : display.getRotation();
        float sizeProgress = ButtonMorph.springProgress(opening.value);
        int width = dp(batteryMode ? 212f + 24f * sizeProgress : 248f + 30f * sizeProgress);
        int height = dp(batteryMode ? 74f + 154f * sizeProgress : 177f + 84f * sizeProgress);
        SideKeyPlayerLayout.Bounds b = SideKeyPlayerLayout.place(
                prefs.right[kind], prefs.y[kind], rotation,
                metrics.getBounds().width(), metrics.getBounds().height(), width, height,
                safe.left, safe.top, safe.right, safe.bottom, dp(8f)
        );
        int x = Math.max(safe.left, Math.min(metrics.getBounds().width() - safe.right - b.width, b.x + Math.round(offsetX.value)));
        int y = Math.max(safe.top, Math.min(metrics.getBounds().height() - safe.bottom - b.height, b.y + Math.round(offsetY.value)));
        ButtonMorph.Anchor a = ButtonMorph.anchor(prefs.right[kind], prefs.y[kind], rotation, metrics.getBounds().width(), metrics.getBounds().height());
        ButtonMorph.Frame frame = ui.host.frame;
        frame.setDocked(a, x, y, b.width, b.height, appearance, d, dp(22f + 4f * expansion));
        int wx = Math.max(0, Math.min(Math.min(x, (int) Math.floor(frame.left)), (int) a.x - dp(14f)));
        int wy = Math.max(0, Math.min(Math.min(y, (int) Math.floor(frame.top)), (int) a.y - dp(14f)));
        int right = Math.min(metrics.getBounds().width(), Math.max(Math.max(x + b.width, (int) Math.ceil(frame.left + frame.width)), (int) Math.ceil(a.x) + dp(14f)));
        int bottom = Math.min(metrics.getBounds().height(), Math.max(Math.max(y + b.height, (int) Math.ceil(frame.top + frame.height)), (int) Math.ceil(a.y) + dp(14f)));
        int flags = (closing || appearance < 0.72f)
                ? params.flags | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                : params.flags & ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        boolean changed = params.x != wx || params.y != wy || params.width != right - wx
                || params.height != bottom - wy || params.flags != flags;
        params.x = wx; params.y = wy; params.width = right - wx; params.height = bottom - wy; params.flags = flags;
        ui.host.edge = a.edge;
        ui.host.appearance = appearance;
        frame.left -= wx;
        frame.top -= wy;
        FrameLayout.LayoutParams cp = (FrameLayout.LayoutParams) ui.card.getLayoutParams();
        if (cp.width != b.width || cp.height != b.height) {
            cp.width = b.width; cp.height = b.height; ui.card.setLayoutParams(cp);
        }
        ui.card.setTranslationX(frame.left + (frame.width - b.width) / 2f);
        ui.card.setTranslationY(frame.top + (frame.height - b.height) / 2f);
        if (changed && ui.host.isAttachedToWindow()) windows.updateViewLayout(ui.host, params);
        ui.host.invalidate();
    }

    private void render() {
        if (ui == null) return;
        applyBounds();
        if (expansion != lastExpansion) {
            lastExpansion = expansion;
            int artSize = dp(42f + 4f * expansion);
            LinearLayout.LayoutParams artLp = (LinearLayout.LayoutParams) ui.art.getLayoutParams();
            if (artLp.width != artSize) { artLp.width = artLp.height = artSize; ui.art.setLayoutParams(artLp); }
            ui.header.setContentDescription(expanded ? SideKeyStrings.t("Collapse player", "Свернуть плеер") : SideKeyStrings.t("Expand player", "Развернуть плеер"));
            boolean showDetails = !batteryMode || expansion > 0.01f;
            ui.details.setVisibility(showDetails ? View.VISIBLE : View.INVISIBLE);
            ui.sourceButton.setVisibility(expansion > 0.35f ? View.VISIBLE : View.GONE);
            ui.details.setImportantForAccessibility(showDetails
                    ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        float artReveal = ButtonMorph.phase(appearance, 0.3f, 0.78f);
        float labelReveal = ButtonMorph.phase(appearance, 0.46f, 0.94f);
        ui.art.setAlpha(artReveal);
        float artScale = 0.88f + 0.12f * artReveal;
        ui.art.setScaleX(artScale); ui.art.setScaleY(artScale);
        ui.labels.setAlpha(labelReveal);
        ui.labels.setTranslationY(dp(6f) * (1f - labelReveal));
        ui.wave.setAlpha(ButtonMorph.phase(appearance, 0.62f, 1f) * (1f - ButtonMorph.phase(expansion, 0.02f, 0.5f)));
        ui.close.setVisibility(expansion > 0.46f ? View.VISIBLE : View.GONE);
        boolean closeEnabled = expanded && expansion > 0.78f;
        if (ui.close.isEnabled() != closeEnabled) ui.close.setEnabled(closeEnabled);
        ui.close.setAlpha(labelReveal * ButtonMorph.phase(expansion, 0.46f, 0.9f));
        float detailsReveal = batteryMode ? ButtonMorph.phase(expansion, 0.22f, 0.89f) : 1f;
        ui.details.setAlpha(labelReveal * detailsReveal);
        ui.details.setTranslationY(dp(12f) * (1f - detailsReveal));
        ui.transport.setAlpha(batteryMode ? 0f : labelReveal);
        ui.sourceButton.setAlpha(ButtonMorph.phase(expansion, 0.54f, 1f));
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
            arm();
        });
    }

    private void expand(boolean value) {
        if (ui == null || closing) return;
        if (!value && choosingSource) chooseSources(false);
        expanded = value;
        opening.target = value ? 1f : 0f;
        tactile(); move(); arm();
    }

    private void reveal(boolean show) { entrance.target = show ? 1f : 0f; move(); }
    private void hide() { if (ui == null || closing) return; closing = true; main.removeCallbacks(timeout); main.removeCallbacks(tick); reveal(false); }
    private void arm() { main.removeCallbacks(timeout); if (ui != null && !closing && !pinned) main.postDelayed(timeout, expanded ? 15000L : 6000L); }
    private void move() { if (moving || ui == null) return; moving = true; motionTime = SystemClock.uptimeMillis(); ui.card.postOnAnimation(motionFrame); }
    private void tactile() { if (prefs != null && prefs.haptics && ui != null) ui.card.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
    private boolean playing() { return playback != null && playback.getState() == PlaybackState.STATE_PLAYING; }
    private boolean can(long action) { return playback != null && (playback.getActions() & action) != 0L; }
    private int dp(float v) { return Math.round(v * d); }
    private static String formatTime(long millis) { long s = Math.max(0L, millis / 1000L); return s / 60L + ":" + (s % 60L < 10L ? "0" : "") + s % 60L; }
    private void safe(Runnable r) { try { r.run(); } catch (Throwable t) { logger.e("sidekey: player error", t); closeImmediately(); } }
}
