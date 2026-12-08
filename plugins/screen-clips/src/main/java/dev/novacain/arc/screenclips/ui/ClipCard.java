package dev.novacain.arc.screenclips.ui;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.animation.PathInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.novacain.arc.screenclips.logic.ClipCardModel;
import dev.novacain.arc.screenclips.logic.ClipStrings;

/**
 * Floating pinned screen-clip card built exclusively with Android framework views.
 */
@SuppressLint("ViewConstructor")
public final class ClipCard extends LinearLayout {
    private final WindowManager windows;
    private final WindowManager.LayoutParams params;
    private final ImageView preview;
    private final LinearLayout actions;
    private final ClipCardModel model;
    private final int touchSlop;
    private final Rect available = new Rect();
    private ValueAnimator settle;

    public ClipCard(
            Context context,
            WindowManager windows,
            WindowManager.LayoutParams params,
            Bitmap clip,
            ClipStrings strings,
            Runnable copy,
            Runnable close
    ) {
        super(context);
        this.windows = windows;
        this.params = params;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        int padding = dp(context, 8);
        this.model = new ClipCardModel(
                clip.getWidth(), clip.getHeight(),
                dp(context, 162), dp(context, 174),
                dp(context, 112), dp(context, 44),
                dp(context, 54), dp(context, 64),
                padding, dp(context, 100)
        );

        boolean dark = isDark(context);
        int surfaceLow = context.getColor(dark
                ? android.R.color.system_neutral1_900
                : android.R.color.system_neutral1_50);
        int surfaceHigh = context.getColor(dark
                ? android.R.color.system_neutral1_800
                : android.R.color.system_neutral1_100);

        setOrientation(VERTICAL);
        setPadding(padding, padding, padding, padding);
        setBackground(rounded(context, surfaceLow, 14));
        setElevation(dp(context, 4));

        preview = new ImageView(context);
        preview.setImageBitmap(clip);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(rounded(context, surfaceHigh, 10));
        preview.setClipToOutline(true);
        preview.setContentDescription(strings.get("clip_label"));
        preview.setOnClickListener(view -> toggle());
        preview.setOnTouchListener(new Drag());
        addView(preview, new LayoutParams(model.expandedWidth, model.expandedHeight));

        actions = new LinearLayout(context);
        actions.setOrientation(VERTICAL);
        actions.setPadding(0, dp(context, 6), 0, 0);
        addAction(strings.get("copy"), true, copy);
        addAction(strings.get("close"), false, close);
        addView(actions, new LayoutParams(model.expandedWidth, LayoutParams.WRAP_CONTENT));
    }

    private void addAction(String text, boolean tonal, Runnable run) {
        Button button = actionButton(getContext(), text, tonal);
        button.setOnClickListener(view -> run.run());
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(getContext(), 2);
        actions.addView(button, lp);
    }

    public static Button actionButton(Context context, String label, boolean tonal) {
        boolean dark = isDark(context);
        int bgColor = tonal
                ? context.getColor(dark ? android.R.color.system_accent1_700 : android.R.color.system_accent1_100)
                : 0x00000000;
        int textColor = tonal
                ? context.getColor(dark ? android.R.color.system_accent1_100 : android.R.color.system_accent1_900)
                : context.getColor(dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_700);
        int rippleColor = dark ? 0x33FFFFFF : 0x1F000000;

        Button button = new Button(context, null, 0, android.R.style.Widget_Material_Button_Borderless);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(textColor);
        button.setMinHeight(dp(context, 44));
        button.setMinimumHeight(dp(context, 44));
        GradientDrawable shape = rounded(context, bgColor, 12);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), shape, rounded(context, 0xFFFFFFFF, 12)));
        return button;
    }

    public void show(float sourceX, float sourceY) {
        readBounds();
        model.chooseInitialSide(sourceX, available.left, available.right);
        params.x = model.edgeX(available.left, available.right);
        params.y = model.clampY(Math.round(sourceY) - model.expandedHeight / 2, available.top, available.bottom);
        windows.addView(this, params);
        setAlpha(0f);
        setTranslationX(dp(getContext(), model.dockRight ? 12 : -12));
        animate().alpha(1f).translationX(0f).setDuration(215)
                .setInterpolator(new PathInterpolator(0.2f, 0.75f, 0.25f, 1f)).start();
    }

    private void toggle() {
        if (settle != null) settle.cancel();
        model.toggleExpanded();
        preview.setLayoutParams(new LayoutParams(model.currentPreviewWidth(), model.currentPreviewHeight()));
        actions.setVisibility(model.expanded ? VISIBLE : GONE);
        fitScreen();
        preview.setAlpha(0.82f);
        preview.animate().alpha(1f).setDuration(175).start();
    }

    public void fitScreen() {
        if (settle != null) settle.cancel();
        readBounds();
        if (isAttachedToWindow()) {
            move(model.edgeX(available.left, available.right), model.clampY(params.y, available.top, available.bottom));
        }
    }

    private void readBounds() {
        WindowMetrics metrics = windows.getMaximumWindowMetrics();
        available.set(metrics.getBounds());
        var bars = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        available.left += bars.left;
        available.top += bars.top;
        available.right -= bars.right;
        available.bottom -= bars.bottom;
    }

    private void move(int x, int y) {
        params.x = x;
        params.y = y;
        windows.updateViewLayout(this, params);
    }

    private void dock() {
        model.updateDockSideFromX(params.x, available.left, available.right);
        settle = ValueAnimator.ofInt(params.x, model.edgeX(available.left, available.right));
        settle.setDuration(250);
        settle.setInterpolator(new PathInterpolator(0.18f, 0.76f, 0.24f, 1f));
        settle.addUpdateListener(animation -> {
            if (isAttachedToWindow()) move((int) animation.getAnimatedValue(), params.y);
        });
        settle.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (settle != null) settle.cancel();
        super.onDetachedFromWindow();
    }

    private final class Drag implements OnTouchListener {
        private float downX;
        private float downY;
        private int x;
        private int y;
        private boolean dragging;

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(View view, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> {
                    if (settle != null) settle.cancel();
                    downX = event.getRawX();
                    downY = event.getRawY();
                    x = params.x;
                    y = params.y;
                    dragging = false;
                }
                case MotionEvent.ACTION_MOVE -> {
                    float dx = event.getRawX() - downX;
                    float dy = event.getRawY() - downY;
                    dragging |= Math.hypot(dx, dy) > touchSlop;
                    if (dragging) {
                        move(
                                model.clampDragX(x + Math.round(dx), available.left, available.right),
                                model.clampY(y + Math.round(dy), available.top, available.bottom)
                        );
                    }
                }
                case MotionEvent.ACTION_UP -> {
                    if (dragging) dock();
                    else view.performClick();
                }
                case MotionEvent.ACTION_CANCEL -> dock();
            }
            return true;
        }
    }

    public static TextView selectionHint(Context context, ClipStrings strings) {
        boolean dark = isDark(context);
        TextView hint = new TextView(context);
        hint.setText(strings.get("select_area"));
        hint.setGravity(Gravity.CENTER);
        hint.setTextSize(14);
        hint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        hint.setTextColor(context.getColor(dark
                ? android.R.color.system_neutral1_900
                : android.R.color.system_neutral1_50));
        hint.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10));
        hint.setBackground(rounded(context, context.getColor(dark
                ? android.R.color.system_neutral1_100
                : android.R.color.system_neutral1_900), 12));
        return hint;
    }

    private static boolean isDark(Context context) {
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private static GradientDrawable rounded(Context context, int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radiusDp));
        return drawable;
    }

    public static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
