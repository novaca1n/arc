package dev.novacain.arc.sidekey.player;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import dev.novacain.arc.sidekey.logic.SideKeyStrings;

/**
 * Programmatic view hierarchy builder for the SystemUI mini player (zero XML resources).
 */
public final class SideKeyPlayerViewBuilder {
    public interface Actions {
        void onToggleExpand();
        void onArtClick();
        void onClose();
        void onTransport(int delta);
        void onSourceButtonClick();
        void onSeekStart();
        void onSeekProgress(int progress);
        void onSeekStop(int progress);
        void onError(Throwable t);
    }

    public final SideKeyPlayerDrawables.MorphHost host;
    public final SideKeyPlayerTouchHandler.CardContainer card;
    public final LinearLayout header;
    public final LinearLayout labels;
    public final LinearLayout details;
    public final LinearLayout transport;
    public final LinearLayout sourceList;
    public final ScrollView sourceScroll;
    public final ImageView art;
    public final TextView title;
    public final TextView artist;
    public final TextView elapsed;
    public final TextView total;
    public final TextView sourceButton;
    public final TextView batteryInfo;
    public final SeekBar seek;
    public final SideKeyPlayerDrawables.WaveView wave;
    public final SideKeyPlayerDrawables.GlyphButton previous;
    public final SideKeyPlayerDrawables.GlyphButton play;
    public final SideKeyPlayerDrawables.GlyphButton next;
    public final SideKeyPlayerDrawables.GlyphButton close;
    public final FrameLayout.LayoutParams headerBounds;

    public SideKeyPlayerViewBuilder(
            Context c,
            float d,
            boolean batteryMode,
            int accent,
            int onAccent,
            int surface,
            int foreground,
            int secondary,
            SideKeyPlayerTouchHandler touchHandler,
            BooleanSupplier isPlaying,
            BooleanSupplier isWaveAnimating,
            Actions actions
    ) {
        card = new SideKeyPlayerTouchHandler.CardContainer(c, touchHandler);
        host = new SideKeyPlayerDrawables.MorphHost(c, surface, (v, e) -> card.onTouchEvent(e));
        host.addView(card);
        card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        card.setOnClickListener(v -> actions.onToggleExpand());

        header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        art = new ImageView(c);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(shape(onAccent, 12f, d));
        art.setClipToOutline(true);
        art.setContentDescription(SideKeyStrings.t("Open music app", "Открыть музыкальное приложение"));
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        art.setOnClickListener(v -> actions.onArtClick());
        header.addView(art, new LinearLayout.LayoutParams(dp(40f, d), dp(40f, d)));

        labels = new LinearLayout(c);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER);
        title = text(c, batteryMode ? 22f : 15f, foreground, true);
        artist = text(c, 12f, secondary, false);
        title.setGravity(Gravity.START);
        artist.setGravity(Gravity.START);
        labels.addView(title);
        labels.addView(artist);
        LinearLayout.LayoutParams labelsLp = new LinearLayout.LayoutParams(0, -2, 1f);
        labelsLp.leftMargin = dp(11f, d);
        labelsLp.rightMargin = dp(6f, d);
        header.addView(labels, labelsLp);

        wave = new SideKeyPlayerDrawables.WaveView(c, accent, d, isPlaying, isWaveAnimating);
        header.addView(wave, new LinearLayout.LayoutParams(dp(26f, d), dp(24f, d)));
        if (batteryMode) wave.setVisibility(View.GONE);

        close = new SideKeyPlayerDrawables.GlyphButton(
                c, 3, d, foreground, onAccent, isPlaying, actions::onClose, () -> actions.onError(null));
        close.setContentDescription(SideKeyStrings.t("Close player", "Закрыть плеер"));

        header.setOnClickListener(v -> actions.onToggleExpand());
        header.setOnTouchListener((v, e) -> touchHandler.handleGesture(c, e));

        int padding = dp(12f, d);
        headerBounds = new FrameLayout.LayoutParams(-1, dp(50f, d));
        headerBounds.setMargins(padding, padding, padding, 0);
        card.addView(header, headerBounds);

        details = new LinearLayout(c);
        details.setOrientation(LinearLayout.VERTICAL);

        seek = new SeekBar(c);
        seek.setMax(1000);
        seek.setProgressTintList(ColorStateList.valueOf(accent));
        seek.setThumbTintList(ColorStateList.valueOf(accent));
        seek.setContentDescription(SideKeyStrings.t("Track position", "Позиция трека"));
        details.addView(seek, new LinearLayout.LayoutParams(-1, dp(28f, d)));

        LinearLayout times = new LinearLayout(c);
        elapsed = text(c, 11f, secondary, false);
        total = text(c, 11f, secondary, false);
        times.addView(elapsed, new LinearLayout.LayoutParams(0, -2, 1f));
        times.addView(total);
        times.setPadding(dp(12f, d), 0, dp(12f, d), 0);
        details.addView(times);

        transport = new LinearLayout(c);
        transport.setGravity(Gravity.CENTER);
        previous = new SideKeyPlayerDrawables.GlyphButton(
                c, -1, d, foreground, onAccent, isPlaying, () -> actions.onTransport(-1), () -> actions.onError(null));
        play = new SideKeyPlayerDrawables.GlyphButton(
                c, 0, d, foreground, onAccent, isPlaying, () -> actions.onTransport(0), () -> actions.onError(null));
        next = new SideKeyPlayerDrawables.GlyphButton(
                c, 1, d, foreground, onAccent, isPlaying, () -> actions.onTransport(1), () -> actions.onError(null));
        previous.setContentDescription(SideKeyStrings.t("Previous track", "Предыдущий трек"));
        next.setContentDescription(SideKeyStrings.t("Next track", "Следующий трек"));
        transport.addView(previous, new LinearLayout.LayoutParams(0, dp(48f, d), 1f));
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(0, dp(48f, d), 1f);
        playLp.setMargins(dp(3f, d), 0, dp(3f, d), 0);
        play.setBackground(shape(accent, 24f, d));
        transport.addView(play, playLp);
        transport.addView(next, new LinearLayout.LayoutParams(0, dp(48f, d), 1f));
        LinearLayout.LayoutParams transportLp = new LinearLayout.LayoutParams(-1, dp(52f, d));
        transportLp.topMargin = dp(2f, d);
        details.addView(transport, transportLp);

        sourceScroll = new ScrollView(c);
        sourceList = new LinearLayout(c);
        sourceList.setOrientation(LinearLayout.VERTICAL);
        sourceScroll.addView(sourceList);
        sourceScroll.setVisibility(View.GONE);
        details.addView(sourceScroll, new LinearLayout.LayoutParams(-1, dp(100f, d)));

        sourceButton = text(c, 12f, accent, true);
        sourceButton.setGravity(Gravity.CENTER);
        sourceButton.setText(SideKeyStrings.t("Media sources", "Источники музыки"));
        sourceButton.setBackground(shape(onAccent, 18f, d));
        sourceButton.setOnClickListener(v -> actions.onSourceButtonClick());
        details.addView(sourceButton, new LinearLayout.LayoutParams(-1, dp(batteryMode ? 40f : 36f, d)));

        batteryInfo = text(c, 13f, secondary, false);
        batteryInfo.setSingleLine(false);
        batteryInfo.setGravity(Gravity.CENTER);
        batteryInfo.setVisibility(View.GONE);
        details.addView(batteryInfo, new LinearLayout.LayoutParams(-1, dp(56f, d)));

        FrameLayout.LayoutParams detailBounds = new FrameLayout.LayoutParams(-1, -2);
        detailBounds.setMargins(padding, padding + headerBounds.height, padding, 0);
        card.addView(details, detailBounds);
        card.addView(close, new FrameLayout.LayoutParams(dp(40f, d), dp(40f, d), Gravity.TOP | Gravity.RIGHT));

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) { actions.onSeekStart(); }
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                if (user) actions.onSeekProgress(value);
            }
            @Override public void onStopTrackingTouch(SeekBar bar) { actions.onSeekStop(bar.getProgress()); }
        });
    }

    public void populateSources(
            Context ctx,
            List<MediaController> available,
            MediaSession.Token activeToken,
            float d,
            int foreground,
            int secondary,
            int surface,
            int onAccent,
            Consumer<MediaSession.Token> onSelect
    ) {
        sourceList.removeAllViews();
        if (available != null) {
            for (MediaController item : available) {
                String name = item.getPackageName();
                try {
                    name = ctx.getPackageManager().getApplicationLabel(
                            ctx.getPackageManager().getApplicationInfo(name, 0)).toString();
                } catch (Exception ignored) {
                }
                TextView row = text(card.getContext(), 14f, foreground, true);
                row.setText(name);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12f, d), 0, dp(12f, d), 0);
                boolean sel = item.getSessionToken().equals(activeToken);
                row.setBackground(shape(sel ? onAccent : surface, 16f, d));
                row.setOnClickListener(v -> onSelect.accept(item.getSessionToken()));
                sourceList.addView(row, new LinearLayout.LayoutParams(-1, dp(48f, d)));
            }
        }
        if (sourceList.getChildCount() == 0) {
            TextView empty = text(card.getContext(), 14f, secondary, false);
            empty.setText(SideKeyStrings.t("No active sessions", "Нет активных сессий"));
            sourceList.addView(empty);
        }
    }

    public static int dp(float value, float d) {
        return Math.round(value * d);
    }

    public static GradientDrawable shape(int color, float radiusDp, float d) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radiusDp, d));
        return bg;
    }

    public static TextView text(Context c, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setTextColor(color);
        t.setTextSize(sp);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, bold ? 600 : 400, false));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }
}
