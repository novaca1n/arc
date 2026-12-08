package dev.novacain.arc.clocks;

import android.content.res.Resources;

import com.android.systemui.plugins.clocks.AlarmData;
import com.android.systemui.plugins.clocks.ClockConfig;
import com.android.systemui.plugins.clocks.ClockController;
import com.android.systemui.plugins.clocks.ClockEventListener;
import com.android.systemui.plugins.clocks.ClockEvents;
import com.android.systemui.plugins.clocks.ClockFaceController;
import com.android.systemui.plugins.clocks.ThemeConfig;
import com.android.systemui.plugins.clocks.WeatherData;
import com.android.systemui.plugins.clocks.ZenData;
import com.nothing.quicklook.calendar.CalendarSimpleData;
import com.novacain.arc.faces.ClockFace;

import java.io.PrintWriter;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.IntFunction;

/**
 * Full clock controller wiring small, large, and snapshot faces with SystemUI clock events.
 */
final class NcController implements ClockController {
    private final String id;
    private final NcFace small;
    private final NcFace large;
    private final NcFace snapshot;
    private final ClockFace[] views;
    private final ClockConfig config;

    NcController(String id, String title, ClockPluginPrefs prefsStore, IntFunction<ClockFace> factory) {
        this.id = id;
        ClockFace vs = factory.apply(ClockFace.FACE_SMALL);
        ClockFace vl = factory.apply(ClockFace.FACE_LARGE);
        ClockFace vn = factory.apply(ClockFace.FACE_SNAPSHOT);
        this.views = new ClockFace[]{vs, vl, vn};
        for (ClockFace v : views) {
            prefsStore.attach(id, v);
        }
        this.small = new NcFace(vs, "lockscreen_clock_view");
        this.large = new NcFace(vl, "lockscreen_clock_view_large");
        this.snapshot = new NcFace(vn, "lockscreen_clock_snapview");
        this.config = new ClockConfig(id, title, "", false, false);
    }

    @Override public ClockConfig getConfig() { return config; }
    @Override public ClockFaceController getSmallClock() { return small; }
    @Override public ClockFaceController getLargeClock() { return large; }
    @Override public ClockFaceController getSnapshotClock() { return snapshot; }
    @Override public ClockEvents getEvents() { return events; }

    @Override
    public void initialize(boolean isDarkTheme, float dozeFraction, float foldFraction, ClockEventListener listener) {
        for (NcFace f : new NcFace[]{small, large, snapshot}) {
            f.getEvents().onThemeChanged(new ThemeConfig(isDarkTheme, f.getTheme().getSeedColor()));
            f.getEvents().onTimeTick();
            f.getEvents().onClockFaceChanged(true, true);
        }
        for (ClockFace v : views) {
            v.setTimeZone(TimeZone.getDefault());
            v.setDoze(dozeFraction);
        }
    }

    @Override
    public void dump(PrintWriter pw) {
        pw.println("ArcClocks " + id + " prefs=" + views[0].getPrefs().toJson());
    }

    private final ClockEvents events = new Events();

    final class Events implements ClockEvents {
        @Override public boolean isReactiveTouchInteractionEnabled() { return false; }
        @Override public void setReactiveTouchInteractionEnabled(boolean enabled) { }
        @Override public void onTimeZoneChanged(TimeZone tz) { for (ClockFace v : views) v.setTimeZone(tz); }
        @Override public void onTimeFormatChanged(boolean is24Hr) { for (ClockFace v : views) v.setSystem24(is24Hr); }
        @Override public void onLocaleChanged(Locale locale) { for (ClockFace v : views) v.refreshTime(); }
        @Override public void onDateChanged() { for (ClockFace v : views) v.refreshTime(); }
        @Override public void onUiModeChanged(Resources resources) { for (ClockFace v : views) v.asView().invalidate(); }
        @Override public void onAlarmDataChanged(AlarmData data) { }
        @Override public void onCalendarDataChanged(CalendarSimpleData data) { }
        @Override public void onWeatherDataChanged(WeatherData data) { }
        @Override public void onWeatherDataChanged(com.nothing.quicklook.weather.WeatherData data) { }
        @Override public void onZenDataChanged(ZenData data) { }
    }
}
