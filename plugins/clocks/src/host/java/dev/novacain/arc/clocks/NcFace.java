package dev.novacain.arc.clocks;

import android.graphics.Point;
import android.graphics.Rect;
import android.view.View;

import com.android.systemui.plugins.clocks.ClockAnimations;
import com.android.systemui.plugins.clocks.ClockAxisStyle;
import com.android.systemui.plugins.clocks.ClockFaceConfig;
import com.android.systemui.plugins.clocks.ClockFaceController;
import com.android.systemui.plugins.clocks.ClockFaceEvents;
import com.android.systemui.plugins.clocks.ClockFaceLayout;
import com.android.systemui.plugins.clocks.ClockTickRate;
import com.android.systemui.plugins.clocks.ThemeConfig;
import com.novacain.arc.faces.ClockFace;

/**
 * Single clock face controller (small / large / snapshot) assigning SystemUI's expected
 * `lockscreen_clock_view*` IDs so `unlock-anim` and `depth` plugins can locate the clock view.
 */
final class NcFace implements ClockFaceController {
    private final ClockFace view;
    private final NcLayout layout;
    private final ClockFaceConfig config = new ClockFaceConfig(ClockTickRate.PER_MINUTE, false, false, false);
    private ThemeConfig theme = new ThemeConfig(true, null);

    NcFace(ClockFace view, String viewIdName) {
        this.view = view;
        View v = view.asView();
        int id = v.getResources().getIdentifier(viewIdName, "id", v.getContext().getPackageName());
        if (id != 0) v.setId(id);
        this.layout = new NcLayout(v);
    }

    @Override public View getView() { return view.asView(); }
    @Override public ClockFaceLayout getLayout() { return layout; }
    @Override public ClockFaceConfig getConfig() { return config; }
    @Override public ThemeConfig getTheme() { return theme; }
    @Override public ClockFaceEvents getEvents() { return events; }
    @Override public ClockAnimations getAnimations() { return animations; }

    @Override
    public void updateClockface(boolean isCentered, boolean isNormalSize) {
        events.onClockFaceChanged(isCentered, isNormalSize);
    }

    private final ClockFaceEvents events = new Events();

    final class Events implements ClockFaceEvents {
        @Override public void onTimeTick() { view.refreshTime(); }
        @Override public void onThemeChanged(ThemeConfig t) {
            theme = t;
            view.setRegionDark(t.isDarkTheme());
            view.setSeedColor(t.getSeedColor());
        }
        @Override public void onFontSettingChanged(float fontSizePx) { view.asView().requestLayout(); }
        @Override public void onTargetRegionChanged(Rect targetRegion) { }
        @Override public void onSecondaryDisplayChanged(boolean onSecondaryDisplay) { }
        @Override public void onDozeChanged(boolean dozing) { if (!dozing) view.setDoze(0f); }
        @Override public void onDozeAmountChanged(float linear, float eased) { view.setDoze(eased); }
        @Override public void onScreenOff(boolean screenOff) { view.setScreenOn(!screenOff); }
        @Override public void onStartedWakingUp() { view.setScreenOn(true); view.refreshTime(); }
        @Override public void onStartedGoingToSleep(boolean isKeyguardVisible) { view.setScreenOn(false); }
        @Override public void onWakefulnessStateChanged(boolean isWakingUp, Point tapPosition) { }
        @Override public void onClockFaceChanged(boolean isCentered, boolean isNormalSize) {
            view.setSystemLayout(isCentered, isNormalSize);
        }
    }

    private final ClockAnimations animations = new Animations();

    final class Animations implements ClockAnimations {
        @Override public void enter() { view.refreshTime(); }
        @Override public void doze(float fraction) { view.setDoze(fraction); }
        @Override public void fold(float fraction) { }
        @Override public void charge() { }
        @Override public void onPositionUpdated(float distance, float fraction) { }
        @Override public void onPositionUpdated(int fromLeft, int direction, float fraction) { }
        @Override public void onPickerCarouselSwiping(float swipingFraction) { }
        @Override public void onFidgetTap(float x, float y) { }
        @Override public void onFontAxesChanged(ClockAxisStyle style) { }
    }
}
