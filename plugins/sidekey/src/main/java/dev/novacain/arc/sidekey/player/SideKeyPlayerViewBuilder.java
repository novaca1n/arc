package dev.novacain.arc.sidekey.player;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.BooleanSupplier;

import dev.novacain.arc.sidekey.logic.ArcOverlayStyle;
import dev.novacain.arc.sidekey.logic.SideKeyStrings;

/**
 * Programmatic monochrome view hierarchy for the top-centered Mini Player and Battery Pill
 * (zero XML resources, zero glowing accents, zero pulsing wave bars).
 */
public final class SideKeyPlayerViewBuilder {
    public interface Actions {
        void onCardClick();
        void onArtClick();
        void onTransport(int delta);
        void onSeekStart();
        void onSeekProgress(int progress);
        void onSeekStop(int progress);
        void onError(Throwable t);
    }

    public final SideKeyPlayerDrawables.CardSurfaceHost host;
    public final SideKeyPlayerTouchHandler.CardContainer card;
    public final ImageView art;
    public final TextView title;
    public final TextView artist;
    public final TextView elapsed;
    public final TextView total;
    public final SideKeyPlayerDrawables.ThinProgressBar progressBar;
    public final SideKeyPlayerDrawables.PillTransportButton previous;
    public final SideKeyPlayerDrawables.PillTransportButton play;
    public final SideKeyPlayerDrawables.PillTransportButton next;
    public final SideKeyPlayerDrawables.ChargingBoltView bolt;
    public final SideKeyPlayerDrawables.MusicPlaceholderDrawable artPlaceholder;

    public SideKeyPlayerViewBuilder(
            Context c,
            float d,
            boolean batteryMode,
            SideKeyPlayerTouchHandler touchHandler,
            BooleanSupplier isPlaying,
            Actions actions
    ) {
        int initialSurface = batteryMode ? ArcOverlayStyle.BATTERY_SURFACE : ArcOverlayStyle.PLAYER_SURFACE;
        card = new SideKeyPlayerTouchHandler.CardContainer(c, touchHandler);
        host = new SideKeyPlayerDrawables.CardSurfaceHost(c, initialSurface, d, (v, e) -> card.onTouchEvent(e));
        host.addView(card, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        card.setOnClickListener(v -> actions.onCardClick());

        artPlaceholder = new SideKeyPlayerDrawables.MusicPlaceholderDrawable();

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        int hPad = dp(16f, d);
        int vPad = dp(14f, d);
        root.setPadding(hPad, vPad, hPad, vPad);
        card.addView(root, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        if (batteryMode) {
            art = null;
            elapsed = null;
            total = null;
            previous = null;
            play = null;
            next = null;

            LinearLayout topRow = new LinearLayout(c);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            title = text(c, 26f, ArcOverlayStyle.TEXT_PRIMARY, true, true);
            title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            topRow.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            bolt = new SideKeyPlayerDrawables.ChargingBoltView(c);
            bolt.setVisibility(View.GONE);
            topRow.addView(bolt, new LinearLayout.LayoutParams(dp(16f, d), dp(16f, d)));
            root.addView(topRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            progressBar = new SideKeyPlayerDrawables.ThinProgressBar(c, d, false);
            progressBar.setEnabled(false);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8f, d));
            barLp.topMargin = dp(8f, d);
            root.addView(progressBar, barLp);

            artist = text(c, 12.5f, ArcOverlayStyle.TEXT_SECONDARY, false, false);
            artist.setGravity(Gravity.START);
            LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            statusLp.topMargin = dp(6f, d);
            root.addView(artist, statusLp);
        } else {
            bolt = null;

            LinearLayout header = new LinearLayout(c);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setOnTouchListener((v, e) -> touchHandler.handleGesture(c, e));

            art = new ImageView(c);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.setBackground(roundedBackground(0xFF18181B, 12f, d));
            art.setClipToOutline(true);
            art.setImageDrawable(artPlaceholder);
            art.setContentDescription(SideKeyStrings.t("Open music app", "Открыть музыкальное приложение"));
            art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            art.setOnClickListener(v -> actions.onArtClick());
            header.addView(art, new LinearLayout.LayoutParams(dp(44f, d), dp(44f, d)));

            LinearLayout labels = new LinearLayout(c);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setGravity(Gravity.CENTER_VERTICAL);
            title = text(c, 15f, ArcOverlayStyle.TEXT_PRIMARY, true, false);
            artist = text(c, 13f, ArcOverlayStyle.TEXT_SECONDARY, false, false);
            labels.addView(title);
            LinearLayout.LayoutParams artistLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            artistLp.topMargin = dp(1f, d);
            labels.addView(artist, artistLp);

            LinearLayout.LayoutParams labelsLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            labelsLp.leftMargin = dp(12f, d);
            header.addView(labels, labelsLp);
            root.addView(header, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44f, d)));

            progressBar = new SideKeyPlayerDrawables.ThinProgressBar(c, d, true);
            progressBar.setContentDescription(SideKeyStrings.t("Track position", "Позиция трека"));
            progressBar.setScrubListener(new SideKeyPlayerDrawables.ThinProgressBar.ScrubListener() {
                @Override public void onScrubStart() { actions.onSeekStart(); }
                @Override public void onScrubProgress(int progress) { actions.onSeekProgress(progress); }
                @Override public void onScrubStop(int progress) { actions.onSeekStop(progress); }
            });
            LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(18f, d));
            seekLp.topMargin = dp(8f, d);
            root.addView(progressBar, seekLp);

            LinearLayout times = new LinearLayout(c);
            times.setOrientation(LinearLayout.HORIZONTAL);
            elapsed = text(c, 11f, ArcOverlayStyle.TEXT_SECONDARY, false, true);
            total = text(c, 11f, ArcOverlayStyle.TEXT_SECONDARY, false, true);
            elapsed.setGravity(Gravity.START);
            total.setGravity(Gravity.END);
            times.addView(elapsed, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            times.addView(total, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams timesLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            timesLp.topMargin = dp(1f, d);
            root.addView(times, timesLp);

            LinearLayout transport = new LinearLayout(c);
            transport.setOrientation(LinearLayout.HORIZONTAL);
            transport.setGravity(Gravity.CENTER_VERTICAL);

            previous = new SideKeyPlayerDrawables.PillTransportButton(
                    c, -1, d, isPlaying, () -> actions.onTransport(-1), () -> actions.onError(null));
            play = new SideKeyPlayerDrawables.PillTransportButton(
                    c, 0, d, isPlaying, () -> actions.onTransport(0), () -> actions.onError(null));
            next = new SideKeyPlayerDrawables.PillTransportButton(
                    c, 1, d, isPlaying, () -> actions.onTransport(1), () -> actions.onError(null));
            previous.setContentDescription(SideKeyStrings.t("Previous track", "Предыдущий трек"));
            next.setContentDescription(SideKeyStrings.t("Next track", "Следующий трек"));

            int btnH = dp(44f, d);
            int gap = dp(8f, d);
            LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(0, btnH, 1f);
            LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(0, btnH, 1f);
            playLp.leftMargin = gap;
            playLp.rightMargin = gap;
            LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(0, btnH, 1f);
            transport.addView(previous, prevLp);
            transport.addView(play, playLp);
            transport.addView(next, nextLp);

            LinearLayout.LayoutParams transportLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, btnH);
            transportLp.topMargin = dp(10f, d);
            root.addView(transport, transportLp);
        }
    }

    public static int dp(float value, float d) {
        return Math.round(value * d);
    }

    private static GradientDrawable roundedBackground(int color, float radiusDp, float d) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radiusDp, d));
        return bg;
    }

    private static TextView text(Context c, float sp, int color, boolean bold, boolean tabular) {
        TextView t = new TextView(c);
        t.setTextColor(color);
        t.setTextSize(sp);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, bold ? 600 : 400, false));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        if (tabular) {
            t.setFontFeatureSettings("tnum");
        }
        return t;
    }
}
