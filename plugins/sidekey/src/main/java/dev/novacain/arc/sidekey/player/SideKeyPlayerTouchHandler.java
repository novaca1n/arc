package dev.novacain.arc.sidekey.player;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import dev.novacain.arc.sidekey.logic.StickyMotion;

/**
 * Handles rubber-band drag, swipe prev/next/expand/dismiss, long-press pin, and outside touches.
 */
public final class SideKeyPlayerTouchHandler {
    public interface Host {
        void onTapCard();
        void onLongPressPin();
        void onSwipeTrack(int delta);
        void onExpandRequested(boolean expanded);
        void onDismissRequested();
        void onOutsideTouch();
        void onDragChanged(float offsetX, float offsetY);
        void onDragReleased();
        void onRearmTimeout();
        void onCancelTimeout();
        void onConfigChanged();
        void onError(Throwable t);
    }

    private final Handler main;
    private final float density;
    private final Host host;
    private float startX;
    private float startY;
    private float dx;
    private float dy;
    private boolean pulled;
    private boolean held;
    private int anchorEdge;

    private final Runnable holdRunnable = new Runnable() {
        @Override
        public void run() {
            if (pulled) return;
            held = true;
            host.onLongPressPin();
        }
    };

    public SideKeyPlayerTouchHandler(Handler main, float density, Host host) {
        this.main = main;
        this.density = density;
        this.host = host;
    }

    public void cancelHold() {
        main.removeCallbacks(holdRunnable);
    }

    public void setAnchorEdge(int edge) {
        this.anchorEdge = edge;
    }

    private boolean isSwipeTowardEdge() {
        return switch (anchorEdge) {
            case 0 -> dx > 54f * density && Math.abs(dx) > Math.abs(dy) * 1.15f;
            case 2 -> dx < -54f * density && Math.abs(dx) > Math.abs(dy) * 1.15f;
            case 1 -> dy > 48f * density && Math.abs(dy) > Math.abs(dx) * 1.15f;
            case 3 -> dy < -48f * density && Math.abs(dy) > Math.abs(dx) * 1.15f;
            default -> false;
        };
    }

    public boolean handleGesture(Context ctx, MotionEvent e) {
        try {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> {
                    startX = e.getRawX();
                    startY = e.getRawY();
                    dx = 0f;
                    dy = 0f;
                    pulled = false;
                    held = false;
                    host.onCancelTimeout();
                    main.postDelayed(holdRunnable, ViewConfiguration.getLongPressTimeout());
                    return true;
                }
                case MotionEvent.ACTION_MOVE -> {
                    dx = e.getRawX() - startX;
                    dy = e.getRawY() - startY;
                    if (Math.hypot(dx, dy) > ViewConfiguration.get(ctx).getScaledTouchSlop()) {
                        pulled = true;
                        cancelHold();
                    }
                    if (pulled) {
                        host.onDragChanged(
                                StickyMotion.rubber(dx, 48f * density),
                                StickyMotion.rubber(dy, 36f * density)
                        );
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    cancelHold();
                    host.onDragReleased();
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && !held) {
                        if (!pulled) {
                            host.onTapCard();
                        } else if (isSwipeTowardEdge() || dy < -54f * density) {
                            host.onDismissRequested();
                        } else if (Math.abs(dx) > 70f * density && Math.abs(dx) > Math.abs(dy) * 1.3f) {
                            host.onSwipeTrack(dx < 0 ? 1 : -1);
                        } else if (dy > 36f * density) {
                            host.onExpandRequested(true);
                        }
                    }
                    host.onRearmTimeout();
                    return true;
                }
                default -> {
                    return false;
                }
            }
        } catch (Throwable t) {
            host.onError(t);
            return false;
        }
    }

    public static final class CardContainer extends FrameLayout {
        private final SideKeyPlayerTouchHandler handler;

        public CardContainer(Context c, SideKeyPlayerTouchHandler handler) {
            super(c);
            this.handler = handler;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                handler.host.onOutsideTouch();
                return false;
            }
            return handler.handleGesture(getContext(), e);
        }

        @Override
        protected void onConfigurationChanged(Configuration newConfig) {
            super.onConfigurationChanged(newConfig);
            handler.host.onConfigChanged();
        }
    }
}
