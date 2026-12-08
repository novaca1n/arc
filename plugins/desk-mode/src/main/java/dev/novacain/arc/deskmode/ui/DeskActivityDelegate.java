package dev.novacain.arc.deskmode.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.OrientationEventListener;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.novacain.arc.sdk.components.PluginActivityDelegate;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.novacain.arc.deskmode.hooks.DeskMonitorHooks;
import dev.novacain.arc.deskmode.logic.DeskTrigger;
import dev.novacain.arc.deskmode.logic.WeatherClient;

/**
 * Desk Mode UI hosted inside {@code PluginActivityProxy}.
 */
public final class DeskActivityDelegate implements PluginActivityDelegate {
    private static final int WHITE = 0xfff6f9f8;
    private static final int MUTED = 0xffbbd2d3;
    private static final int ACCENT = 0xffa0efdd;
    private static final long WEATHER_INTERVAL = 15 * 60 * 1000L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newSingleThreadExecutor();

    private Activity host;
    private SharedPreferences storage;
    private TextView time, date, charge, temperature, condition, locality, weatherNote, sceneButton;
    private SkyView sky;
    private OrientationEventListener sensor;
    private DeskTrigger.Posture posture = DeskTrigger.Posture.UNKNOWN;
    private WeatherClient.Place place;
    private WeatherClient.Current current;
    private WeatherClient.Scene demo;
    private boolean active, automatic, plugged, weatherError;
    private long nextFetch;
    private int revision, searchRevision;

    private final Runnable portraitExit = () -> {
        if (host != null) host.finish();
    };

    private final Runnable clock = new Runnable() {
        @Override
        public void run() {
            if (!active || host == null) return;
            updateClock();
            if (place != null && SystemClock.elapsedRealtime() >= nextFetch) refreshWeather();
            main.postDelayed(this, 60000 - System.currentTimeMillis() % 60000);
        }
    };

    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                readBattery(intent);
            } else if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                if (automatic && host != null) host.finish();
            } else {
                updateClock();
            }
        }
    };

    @Override
    public void onCreate(Activity host, Bundle savedInstanceState) {
        this.host = host;
        host.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        automatic = host.getIntent().getBooleanExtra(DeskMonitorHooks.EXTRA_AUTO, false);
        storage = host.getSharedPreferences("desk_mode_plugin", Context.MODE_PRIVATE);
        restoreWeather();
        host.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sensor = new OrientationEventListener(host) {
            @Override
            public void onOrientationChanged(int angle) {
                DeskTrigger.Posture next = DeskTrigger.posture(angle);
                if (posture == next) return;
                posture = next;
                main.removeCallbacks(portraitExit);
                if (active && automatic && posture == DeskTrigger.Posture.PORTRAIT) {
                    main.postDelayed(portraitExit, 600);
                }
            }
        };
        build();
        immersive();
    }

    @Override
    public void onNewIntent(Activity host, Intent intent) {
        if (active && !automatic && intent.getBooleanExtra(DeskMonitorHooks.EXTRA_AUTO, false)) return;
        host.setIntent(intent);
        automatic = intent.getBooleanExtra(DeskMonitorHooks.EXTRA_AUTO, false);
        if (active) {
            if (automatic && sensor.canDetectOrientation()) sensor.enable();
            else sensor.disable();
            if (automatic && !plugged) host.finish();
        }
    }

    @Override
    public void onStart(Activity host) {
        active = true;
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        Intent batteryState = host.registerReceiver(events, filter, Context.RECEIVER_NOT_EXPORTED);
        if (batteryState != null) readBattery(batteryState);
        if (automatic && sensor.canDetectOrientation()) sensor.enable();
        sky.running(true);
        renderWeather();
        clock.run();
    }

    @Override
    public void onResume(Activity host) {
        immersive();
    }

    @Override
    public void onStop(Activity host) {
        active = false;
        posture = DeskTrigger.Posture.UNKNOWN;
        if (sensor != null) sensor.disable();
        try {
            host.unregisterReceiver(events);
        } catch (IllegalArgumentException ignored) {
        }
        main.removeCallbacks(clock);
        main.removeCallbacks(portraitExit);
        if (sky != null) sky.running(false);
        if (automatic && !host.isChangingConfigurations()) host.finish();
    }

    @Override
    public void onDestroy(Activity host) {
        network.shutdownNow();
    }

    private void immersive() {
        if (host == null) return;
        WindowInsetsController bars = host.getWindow().getInsetsController();
        if (bars == null) return;
        bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(WindowInsets.Type.systemBars());
    }

    private void build() {
        FrameLayout root = new FrameLayout(host);
        sky = new SkyView(host);
        root.addView(sky, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout layout = new LinearLayout(host);
        layout.setOrientation(LinearLayout.VERTICAL);
        root.addView(layout, new FrameLayout.LayoutParams(-1, -1));
        layout.setPadding(dp(32), dp(14), dp(32), dp(14));
        layout.setOnApplyWindowInsetsListener((view, insets) -> {
            var cutout = insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout());
            view.setPadding(dp(32) + cutout.left, dp(14) + cutout.top, dp(32) + cutout.right, dp(14) + cutout.bottom);
            return insets;
        });

        LinearLayout toolbar = new LinearLayout(host);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        charge = label(12, ACCENT, true);
        toolbar.addView(charge, new LinearLayout.LayoutParams(0, -2, 1));
        sceneButton = chip(tr("Effects", "Эффекты"), this::chooseScene);
        toolbar.addView(sceneButton);
        TextView city = chip(tr("City", "Город"), this::searchCity);
        var cityBounds = new LinearLayout.LayoutParams(-2, -2);
        cityBounds.setMarginStart(dp(8));
        toolbar.addView(city, cityBounds);
        TextView exit = chip("×", () -> host.finish());
        exit.setContentDescription(tr("Close Desk Mode", "Закрыть настольный режим"));
        var exitBounds = new LinearLayout.LayoutParams(dp(48), -2);
        exitBounds.setMarginStart(dp(8));
        toolbar.addView(exit, exitBounds);
        layout.addView(toolbar);

        LinearLayout columns = new LinearLayout(host);
        columns.setGravity(Gravity.CENTER_VERTICAL);
        layout.addView(columns, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout clockBlock = new LinearLayout(host);
        clockBlock.setOrientation(LinearLayout.VERTICAL);
        clockBlock.setGravity(Gravity.CENTER_VERTICAL);
        time = label(105, WHITE, false);
        time.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        time.setIncludeFontPadding(false);
        time.setMaxLines(1);
        time.setAutoSizeTextTypeUniformWithConfiguration(44, 128, 2, TypedValue.COMPLEX_UNIT_SP);
        clockBlock.addView(time, new LinearLayout.LayoutParams(-1, dp(134)));
        date = label(18, MUTED, false);
        date.setMaxLines(2);
        clockBlock.addView(date);
        columns.addView(clockBlock, new LinearLayout.LayoutParams(0, -2, 1.48f));

        LinearLayout weather = new LinearLayout(host);
        weather.setOrientation(LinearLayout.VERTICAL);
        weather.setPadding(dp(22), dp(14), dp(22), dp(14));
        weather.setBackground(panel(0xc9142835, 24));
        temperature = label(54, WHITE, false);
        temperature.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        temperature.setIncludeFontPadding(false);
        temperature.setSingleLine(true);
        condition = label(17, ACCENT, true);
        locality = label(13, MUTED, false);
        locality.setMaxLines(2);
        weatherNote = label(11, MUTED, false);
        weatherNote.setPadding(0, dp(9), 0, 0);
        weather.addView(temperature);
        weather.addView(condition);
        weather.addView(locality);
        weather.addView(weatherNote);
        var weatherBounds = new LinearLayout.LayoutParams(0, -2, 1);
        weatherBounds.setMarginStart(dp(24));
        columns.addView(weather, weatherBounds);

        TextView credit = label(10, MUTED, false);
        credit.setText("Weather data: Open-Meteo");
        credit.setGravity(Gravity.END);
        layout.addView(credit);
        host.setContentView(root);
    }

    private TextView label(int size, int color, boolean bold) {
        TextView view = new TextView(host);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(Typeface.DEFAULT, bold ? 600 : 400, false));
        return view;
    }

    private TextView chip(String name, Runnable action) {
        TextView view = label(13, WHITE, true);
        view.setText(name);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setPadding(dp(14), 0, dp(14), 0);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44a0efdd), panel(0x6615242e, 24), null));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private GradientDrawable panel(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), 0x3097bfcc);
        return drawable;
    }

    private void updateClock() {
        LocalDateTime now = LocalDateTime.now();
        String pattern = DateFormat.is24HourFormat(host) ? "HH:mm" : "h:mm";
        time.setText(now.format(DateTimeFormatter.ofPattern(pattern, locale())));
        date.setText(now.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale())));
        renderWeather();
    }

    private void readBattery(Intent state) {
        int level = state.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = state.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int battery = level >= 0 && scale > 0 ? Math.round(100f * level / scale) : -1;
        plugged = state.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        String status = plugged ? tr("ON POWER", "ОТ СЕТИ") : tr("ON BATTERY", "ОТ БАТАРЕИ");
        charge.setText(battery < 0 ? status : status + "  ·  " + battery + "%");
        if (automatic && !plugged && host != null) host.finish();
    }

    private void chooseScene() {
        WeatherClient.Scene[] scenes = WeatherClient.Scene.values();
        String[] choices = new String[scenes.length + 1];
        choices[0] = tr("Live weather", "Текущая погода");
        for (int i = 0; i < scenes.length; i++) choices[i + 1] = title(scenes[i]);
        new AlertDialog.Builder(host).setTitle(tr("Weather effects", "Эффекты погоды"))
                .setSingleChoiceItems(choices, demo == null ? 0 : demo.ordinal() + 1, (dialog, chosen) -> {
                    demo = chosen == 0 ? null : scenes[chosen - 1];
                    renderWeather();
                    dialog.dismiss();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void searchCity() {
        EditText query = new EditText(host);
        query.setSingleLine(true);
        query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        query.setHint(tr("City name", "Название города"));
        AlertDialog picker = new AlertDialog.Builder(host).setTitle(tr("City for weather", "Город для погоды"))
                .setView(query).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(tr("Search", "Найти"), null).create();
        picker.setOnShowListener(dialog -> picker.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = query.getText().toString().strip();
            if (name.length() < 2) {
                query.setError(tr("Enter at least two characters", "Введи хотя бы две буквы"));
                return;
            }
            picker.dismiss();
            weatherNote.setText(tr("Searching…", "Поиск…"));
            int search = ++searchRevision;
            String language = locale().getLanguage();
            network.execute(() -> {
                try {
                    List<WeatherClient.Place> places = WeatherClient.find(name, language);
                    main.post(() -> {
                        if (!active || host.isFinishing() || search != searchRevision) return;
                        renderWeather();
                        if (places.isEmpty()) {
                            weatherNote.setText(tr("City not found", "Город не найден"));
                            return;
                        }
                        String[] names = places.stream().map(p -> p.name).toArray(String[]::new);
                        new AlertDialog.Builder(host).setTitle(tr("Select city", "Выбери город")).setItems(names, (d, i) -> {
                            place = places.get(i);
                            current = null;
                            demo = null;
                            storage.edit().putString("city", place.name)
                                    .putString("lat", Double.toString(place.latitude))
                                    .putString("lon", Double.toString(place.longitude)).remove("readAt").apply();
                            refreshWeather();
                        }).setNegativeButton(android.R.string.cancel, null).show();
                    });
                } catch (Exception failure) {
                    main.post(() -> {
                        if (active && !host.isFinishing() && search == searchRevision) {
                            weatherNote.setText(tr("City search unavailable", "Поиск города недоступен"));
                        }
                    });
                }
            });
        }));
        picker.show();
    }

    private void refreshWeather() {
        WeatherClient.Place requested = place;
        if (requested == null) return;
        nextFetch = SystemClock.elapsedRealtime() + WEATHER_INTERVAL;
        int request = ++revision;
        weatherError = false;
        renderWeather();
        network.execute(() -> {
            try {
                WeatherClient.Current result = WeatherClient.current(requested);
                main.post(() -> {
                    if (host == null || host.isDestroyed() || request != revision) return;
                    current = result;
                    storage.edit().putLong("readAt", result.readAt).putInt("degrees", result.degrees)
                            .putString("scene", result.scene.name()).putBoolean("day", result.day).apply();
                    renderWeather();
                });
            } catch (Exception failure) {
                main.post(() -> {
                    if (host == null || host.isDestroyed() || request != revision) return;
                    weatherError = true;
                    nextFetch = SystemClock.elapsedRealtime() + 5 * 60000L;
                    renderWeather();
                });
            }
        });
    }

    private void restoreWeather() {
        String city = storage.getString("city", null);
        if (city == null) return;
        try {
            place = new WeatherClient.Place(city, Double.parseDouble(storage.getString("lat", "")), Double.parseDouble(storage.getString("lon", "")));
            long cachedAt = storage.getLong("readAt", 0);
            if (cachedAt == 0) return;
            current = new WeatherClient.Current(storage.getInt("degrees", 0), WeatherClient.Scene.valueOf(storage.getString("scene", "CLEAR")),
                    storage.getBoolean("day", false), cachedAt);
            long age = System.currentTimeMillis() - cachedAt;
            if (age >= 0 && age < WEATHER_INTERVAL) nextFetch = SystemClock.elapsedRealtime() + WEATHER_INTERVAL - age;
        } catch (IllegalArgumentException ignored) {
            current = null;
        }
    }

    private void renderWeather() {
        int hour = LocalDateTime.now().getHour();
        boolean day = current == null ? hour >= 7 && hour < 19 : current.day;
        boolean stale = current != null && System.currentTimeMillis() - current.readAt > 2 * WEATHER_INTERVAL;
        WeatherClient.Scene scene = demo != null ? demo : current != null ? current.scene : WeatherClient.Scene.CLEAR;
        sky.show(scene, day);
        sceneButton.setText(demo == null ? tr("Effects", "Эффекты") : tr("Demo", "Демо"));
        temperature.setText(current == null || demo != null ? "—" : current.degrees + "°");
        condition.setText(demo != null || current != null ? title(scene) : tr("Weather", "Погода"));
        locality.setText(place == null ? tr("Choose a city", "Выбери город") : place.name);
        weatherNote.setText(demo != null ? tr("Effect preview", "Предпросмотр эффекта")
                : current == null && place == null ? tr("Live conditions", "Текущие условия")
                : weatherError ? (current == null ? tr("Weather unavailable", "Погода недоступна") : tr("Last available report", "Последние доступные данные"))
                : current == null ? tr("Updating…", "Обновление…")
                : stale ? tr("Last available report", "Последние доступные данные") : tr("Current conditions", "Текущие условия"));
    }

    private String title(WeatherClient.Scene scene) { return tr(scene.en, scene.ru); }
    private Locale locale() { return host.getResources().getConfiguration().getLocales().get(0); }
    private String tr(String en, String ru) { return "ru".equals(locale().getLanguage()) ? ru : en; }
    private int dp(int value) { return Math.round(value * host.getResources().getDisplayMetrics().density); }
}
