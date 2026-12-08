package dev.novacain.arc.screenclips.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import dev.novacain.arc.screenclips.logic.ClipStrings;
import dev.novacain.arc.screenclips.logic.SelectionMath;

/**
 * Full-screen overlay view for dragging a rectangular selection over a captured frame.
 */
@SuppressLint("ViewConstructor")
public final class SelectionView extends View {
    public interface OnSelection {
        void accept(Rect sourceBounds);
    }

    private final Bitmap frame;
    private final OnSelection onSelection;
    private final RectF selected = new RectF();
    private final RectF screen = new RectF();
    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint shadePaint = new Paint();
    private final Paint outlineContrast = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float startX;
    private float startY;

    public SelectionView(Context context, Bitmap frame, ClipStrings strings, OnSelection onSelection) {
        super(context);
        this.frame = frame;
        this.onSelection = onSelection;
        setContentDescription(strings.get("select_area"));
        shadePaint.setColor(0x9C000000);
        float d = getResources().getDisplayMetrics().density;
        outlineContrast.setColor(context.getColor(android.R.color.system_accent1_900));
        outlineContrast.setStyle(Paint.Style.STROKE);
        outlineContrast.setStrokeWidth(4f * d);
        outlinePaint.setColor(context.getColor(android.R.color.system_accent1_200));
        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeWidth(2f * d);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        screen.set(0f, 0f, getWidth(), getHeight());
        canvas.drawBitmap(frame, null, screen, imagePaint);
        canvas.save();
        canvas.clipOutRect(selected);
        canvas.drawRect(screen, shadePaint);
        canvas.restore();
        if (!selected.isEmpty()) {
            canvas.drawRect(selected, outlineContrast);
            canvas.drawRect(selected, outlinePaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = SelectionMath.clamp(event.getX(), 0f, getWidth());
        float y = SelectionMath.clamp(event.getY(), 0f, getHeight());
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                startX = x;
                startY = y;
                selected.setEmpty();
            }
            case MotionEvent.ACTION_MOVE -> updateSelection(x, y);
            case MotionEvent.ACTION_UP -> {
                updateSelection(x, y);
                float minimum = 12f * getResources().getDisplayMetrics().density;
                SelectionMath.PixelRect px = SelectionMath.toBitmapRect(
                        startX, startY, x, y,
                        getWidth(), getHeight(),
                        frame.getWidth(), frame.getHeight(),
                        minimum
                );
                if (px != null) {
                    onSelection.accept(new Rect(px.left, px.top, px.right, px.bottom));
                    return true;
                }
                performClick();
                selected.setEmpty();
            }
            case MotionEvent.ACTION_CANCEL -> selected.setEmpty();
            default -> {
                return true;
            }
        }
        invalidate();
        return true;
    }

    private void updateSelection(float x, float y) {
        selected.set(Math.min(x, startX), Math.min(y, startY), Math.max(x, startX), Math.max(y, startY));
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}
