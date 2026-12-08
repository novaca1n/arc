package dev.novacain.arc.clocks;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;

import com.android.systemui.plugins.clocks.ClockController;
import com.android.systemui.plugins.clocks.ClockMessageBuffers;
import com.android.systemui.plugins.clocks.ClockMetadata;
import com.android.systemui.plugins.clocks.ClockPickerConfig;
import com.android.systemui.plugins.clocks.ClockProvider;
import com.android.systemui.plugins.clocks.ClockSettings;
import com.novacain.arc.faces.ClockFace;
import com.novacain.arc.sdk.ArcLogger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Clock provider registered into SystemUI's ClockRegistry alongside Nothing's NTClockProvider.
 */
final class NcProvider implements ClockProvider {
    interface FaceFactory {
        ClockFace create(Context context, String id, int face);
    }

    private final Context context;
    private final ClockPluginPrefs prefsStore;
    private final ArcLogger logger;
    private final Map<String, String> titles;
    private final FaceFactory factory;

    NcProvider(Context context, ClockPluginPrefs prefsStore, ArcLogger logger,
               Map<String, String> titles, FaceFactory factory) {
        this.context = context;
        this.prefsStore = prefsStore;
        this.logger = logger;
        this.titles = titles;
        this.factory = factory;
    }

    @Override
    public List<ClockMetadata> getClocks() {
        List<ClockMetadata> list = new ArrayList<>();
        for (String id : titles.keySet()) {
            list.add(new ClockMetadata(id, false, null));
        }
        return list;
    }

    @Override
    public ClockController createClock(ClockSettings settings) {
        String id = settings != null ? settings.getClockId() : null;
        String title = id == null ? null : titles.get(id);
        if (title == null) return null;
        NcController controller = new NcController(id, title, prefsStore,
                face -> factory.create(context, id, face));
        logger.i("clocks: created " + id);
        return controller;
    }

    @Override
    public ClockPickerConfig getClockPickerConfig(ClockSettings settings) {
        String id = settings != null ? settings.getClockId() : null;
        String title = id == null ? null : titles.get(id);
        return title == null ? null : new ClockPickerConfig(id, title, "", new ColorDrawable(0));
    }

    @Override
    public void initialize(ClockMessageBuffers buffers) {
    }
}
