package com.limelight.binding.input.touch;

import android.view.MotionEvent;

import java.util.ArrayList;

/** Adds document zoom to touchscreen trackpad mode without replacing its mouse handling. */
public final class TrackpadPinchHandler {
    public interface Listener {
        void replayTouchEvent(MotionEvent event);
        void cancelMouseGesture();
        void zoom(int wheelClicks);
    }

    private enum State { IDLE, PENDING, SCROLL, PINCH, DRAIN }

    private static final double LOG_ZOOM_STEP = Math.log(1.10);
    private static final int MAX_PENDING_EVENTS = 64;
    private final Listener listener;
    private final float slop;
    private final ArrayList<MotionEvent> pendingEvents = new ArrayList<>();
    private State state = State.IDLE;
    private double initialSpan;
    private double initialCenterX;
    private double initialCenterY;
    private double zoomSpan;
    private double pendingZoom;

    public TrackpadPinchHandler(float density, Listener listener) {
        this.slop = 8 * density;
        this.listener = listener;
    }

    /** Returns true only for events withheld from the existing trackpad implementation. */
    public boolean onTouchEvent(MotionEvent event, boolean dragging) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            reset();
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            reset();
            return false;
        }

        // Once a pinch owns a gesture, swallow its remaining contacts. In particular,
        // lifting one finger must not turn the other into a mouse move or right click.
        if (state == State.PINCH || state == State.DRAIN) {
            if (action == MotionEvent.ACTION_MOVE && event.getPointerCount() == 2 && state == State.PINCH) {
                updateZoom(span(event));
            } else if (action == MotionEvent.ACTION_UP) {
                reset();
            } else if (action == MotionEvent.ACTION_POINTER_UP || event.getPointerCount() != 2) {
                state = State.DRAIN;
            }
            return true;
        }

        if (action == MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount() == 2 && state == State.IDLE) {
            // Preserve double-tap dragging, including adding a second contact during a drag.
            if (dragging) {
                state = State.SCROLL;
            } else {
                initialSpan = span(event);
                initialCenterX = (event.getX(0) + event.getX(1)) / 2.0;
                initialCenterY = (event.getY(0) + event.getY(1)) / 2.0;
                state = State.PENDING;
            }
            return false;
        }

        if (state == State.PENDING) {
            if (action == MotionEvent.ACTION_MOVE && event.getPointerCount() == 2) {
                pendingEvents.add(MotionEvent.obtain(event));
                double currentSpan = span(event);
                double spanChange = Math.abs(currentSpan - initialSpan);
                double centerTravel = Math.hypot(
                        (event.getX(0) + event.getX(1)) / 2.0 - initialCenterX,
                        (event.getY(0) + event.getY(1)) / 2.0 - initialCenterY);

                // A stationary finger plus a moving finger is also a pinch. Compare
                // spacing with centroid travel, rather than requiring opposite motion.
                if (initialSpan >= 2 * slop && currentSpan > 0 &&
                        spanChange >= Math.max(slop, initialSpan * 0.05) &&
                        spanChange > centerTravel * 1.5) {
                    clearPendingEvents();
                    state = State.PINCH;
                    zoomSpan = initialSpan;
                    pendingZoom = 0;
                    listener.cancelMouseGesture();
                    updateZoom(currentSpan);
                } else if (centerTravel >= slop || pendingEvents.size() >= MAX_PENDING_EVENTS) {
                    state = State.SCROLL;
                    replayPendingEvents();
                }
                return true;
            }

            // A small two-finger tap stays a right click. Replay all withheld movement
            // before forwarding its up event, preserving the original tap/scroll rules.
            state = State.SCROLL;
            replayPendingEvents();
        }

        if (action == MotionEvent.ACTION_UP) {
            reset();
        }
        return false;
    }

    private static double span(MotionEvent event) {
        return Math.hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0));
    }

    private void updateZoom(double currentSpan) {
        if (currentSpan <= 0) {
            return;
        }
        pendingZoom += Math.log(currentSpan / zoomSpan) / LOG_ZOOM_STEP;
        zoomSpan = currentSpan;
        int clicks = (int) pendingZoom;
        if (clicks != 0) {
            // Bound output after a discontinuity in the touch coordinates.
            listener.zoom(Math.max(-20, Math.min(20, clicks)));
            pendingZoom -= clicks;
        }
    }

    private void replayPendingEvents() {
        try {
            for (MotionEvent event : pendingEvents) {
                listener.replayTouchEvent(event);
            }
        } finally {
            clearPendingEvents();
        }
    }

    private void clearPendingEvents() {
        for (MotionEvent event : pendingEvents) {
            event.recycle();
        }
        pendingEvents.clear();
    }

    public void reset() {
        clearPendingEvents();
        state = State.IDLE;
        pendingZoom = 0;
    }

    /** Abandon withheld motion when the input mode or activity changes. */
    public void cancel() {
        if (state == State.PENDING) {
            listener.cancelMouseGesture();
        }
        reset();
    }
}
