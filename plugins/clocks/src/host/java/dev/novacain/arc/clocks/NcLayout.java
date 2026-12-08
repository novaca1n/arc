package dev.novacain.arc.clocks;

import android.view.View;

import androidx.constraintlayout.widget.ConstraintSet;

import com.android.systemui.plugins.clocks.AodClockBurnInModel;
import com.android.systemui.plugins.clocks.ClockFaceLayout;
import com.android.systemui.plugins.clocks.ClockPreviewConfig;
import com.android.systemui.plugins.clocks.DefaultClockFaceLayout;

import java.util.List;

/**
 * Lockscreen clock layout wrapper that resets Nothing's fixed `small_clock_height`
 * to `WRAP_CONTENT` so widgets and notifications shift downward naturally.
 */
final class NcLayout implements ClockFaceLayout {
    private final View view;
    private final DefaultClockFaceLayout base;

    NcLayout(View view) {
        this.view = view;
        this.base = new DefaultClockFaceLayout(view);
    }

    @Override
    public List<View> getViews() {
        return base.getViews();
    }

    @Override
    public ConstraintSet applyConstraints(ConstraintSet constraints) {
        ConstraintSet c = base.applyConstraints(constraints);
        if (view.getId() != View.NO_ID) {
            c.constrainHeight(view.getId(), ConstraintSet.WRAP_CONTENT);
            c.constrainMaxHeight(view.getId(), 0);
        }
        return c;
    }

    @Override
    public ConstraintSet applyPreviewConstraints(ClockPreviewConfig config, ConstraintSet constraints, boolean isWidgetExpanded) {
        ConstraintSet c = base.applyPreviewConstraints(config, constraints, isWidgetExpanded);
        if (view.getId() != View.NO_ID) {
            c.constrainHeight(view.getId(), ConstraintSet.WRAP_CONTENT);
        }
        return c;
    }

    @Override
    public void applyAodBurnIn(AodClockBurnInModel model) {
        base.applyAodBurnIn(model);
    }
}
