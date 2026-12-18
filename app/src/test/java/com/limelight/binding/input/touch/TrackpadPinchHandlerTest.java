package com.limelight.binding.input.touch;

import android.view.InputDevice;
import android.view.MotionEvent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class TrackpadPinchHandlerTest {
    private TrackpadPinchHandler handler;
    private final List<Long> replayedTimes = new ArrayList<>();
    private final List<Integer> zoomClicks = new ArrayList<>();
    private int cancellations;
    private long time;

    @Before
    public void setUp() {
        handler = new TrackpadPinchHandler(1, new TrackpadPinchHandler.Listener() {
            @Override
            public void replayTouchEvent(MotionEvent event) {
                replayedTimes.add(event.getEventTime());
            }

            @Override
            public void cancelMouseGesture() {
                cancellations++;
            }

            @Override
            public void zoom(int clicks) {
                zoomClicks.add(clicks);
            }
        });
    }

    private boolean touch(int action, boolean dragging, float... xy) {
        int count = xy.length / 2;
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            props[i] = new MotionEvent.PointerProperties();
            props[i].id = i;
            props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = xy[i * 2];
            coords[i].y = xy[i * 2 + 1];
            coords[i].pressure = 1;
            coords[i].size = 1;
        }
        MotionEvent event = MotionEvent.obtain(0, ++time * 10, action, count,
                props, coords, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        try {
            return handler.onTouchEvent(event, dragging);
        } finally {
            event.recycle();
        }
    }

    private void startPair() {
        assertFalse(touch(MotionEvent.ACTION_DOWN, false, 100, 100));
        assertFalse(touch(MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                false, 100, 100, 300, 100));
    }

    @Test
    public void singleFingerMovementAndDoubleTapAreNotIntercepted() {
        assertFalse(touch(MotionEvent.ACTION_DOWN, false, 100, 100));
        assertFalse(touch(MotionEvent.ACTION_MOVE, false, 140, 160));
        assertFalse(touch(MotionEvent.ACTION_UP, false, 140, 160));
        assertFalse(touch(MotionEvent.ACTION_DOWN, true, 140, 160));
        assertFalse(touch(MotionEvent.ACTION_MOVE, true, 200, 200));
        assertFalse(touch(MotionEvent.ACTION_UP, true, 200, 200));
        assertEquals(0, cancellations);
        assertTrue(zoomClicks.isEmpty());
    }

    @Test
    public void spreadingFingersZoomsInAndCancelsMouseGestureOnce() {
        startPair();
        assertTrue(touch(MotionEvent.ACTION_MOVE, false, 80, 100, 320, 100));
        assertEquals(1, cancellations);
        assertFalse(zoomClicks.isEmpty());
        assertTrue(zoomClicks.get(0) > 0);
        assertTrue(replayedTimes.isEmpty());
        assertTrue(touch(MotionEvent.ACTION_MOVE, false, 60, 100, 340, 100));
        assertEquals(1, cancellations);
    }

    @Test
    public void bringingFingersTogetherZoomsOut() {
        startPair();
        assertTrue(touch(MotionEvent.ACTION_MOVE, false, 125, 100, 275, 100));
        assertTrue(zoomClicks.get(0) < 0);
    }

    @Test
    public void stationaryFingerCanAnchorPinch() {
        startPair();
        assertTrue(touch(MotionEvent.ACTION_MOVE, false, 100, 100, 340, 100));
        assertEquals(1, cancellations);
        assertTrue(zoomClicks.get(0) > 0);
    }

    @Test
    public void verticalScrollReplaysPendingMotionInOriginalOrder() {
        startPair();
        assertTrue(touch(MotionEvent.ACTION_MOVE, false, 100, 103, 300, 103));
        assertTrue(touch(MotionEvent.ACTION_MOVE, false, 100, 120, 300, 120));
        assertEquals(2, replayedTimes.size());
        assertTrue(replayedTimes.get(0) < replayedTimes.get(1));
        assertFalse(touch(MotionEvent.ACTION_MOVE, false, 100, 150, 300, 150));
        assertEquals(0, cancellations);
        assertTrue(zoomClicks.isEmpty());
    }

    @Test
    public void horizontalScrollAndLaterFingerSeparationStayScrolling() {
        startPair();
        assertTrue(touch(MotionEvent.ACTION_MOVE, false, 120, 100, 320, 100));
        assertFalse(touch(MotionEvent.ACTION_MOVE, false, 100, 100, 350, 100));
        assertTrue(zoomClicks.isEmpty());
    }

    @Test
    public void twoFingerTapIsForwardedWithItsSmallMovements() {
        startPair();
        assertTrue(touch(MotionEvent.ACTION_MOVE, false, 101, 100, 301, 100));
        assertFalse(touch(MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                false, 101, 100, 301, 100));
        assertEquals(1, replayedTimes.size());
        assertFalse(touch(MotionEvent.ACTION_UP, false, 101, 100));
        assertEquals(0, cancellations);
    }

    @Test
    public void remainingFingerAfterPinchCannotMoveOrClickMouse() {
        startPair();
        touch(MotionEvent.ACTION_MOVE, false, 80, 100, 320, 100);
        assertTrue(touch(MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                false, 80, 100, 320, 100));
        assertTrue(touch(MotionEvent.ACTION_MOVE, false, 90, 110));
        assertTrue(touch(MotionEvent.ACTION_UP, false, 90, 110));
        assertFalse(touch(MotionEvent.ACTION_DOWN, false, 90, 110));
        assertFalse(touch(MotionEvent.ACTION_MOVE, false, 100, 120));
    }

    @Test
    public void secondFingerDuringDoubleTapDragDoesNotEnablePinch() {
        touch(MotionEvent.ACTION_DOWN, true, 100, 100);
        assertFalse(touch(MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                true, 100, 100, 300, 100));
        assertFalse(touch(MotionEvent.ACTION_MOVE, true, 80, 100, 320, 100));
        assertEquals(0, cancellations);
        assertTrue(zoomClicks.isEmpty());
    }

    @Test
    public void cancellationDropsBufferedMovesAndAllowsNextGesture() {
        startPair();
        touch(MotionEvent.ACTION_MOVE, false, 101, 100, 301, 100);
        assertFalse(touch(MotionEvent.ACTION_CANCEL, false, 101, 100, 301, 100));
        assertTrue(replayedTimes.isEmpty());
        startPair();
        touch(MotionEvent.ACTION_MOVE, false, 80, 100, 320, 100);
        assertEquals(1, cancellations);
    }

    @Test
    public void thirdFingerBeforePinchLeavesExistingMultifingerHandlingInCharge() {
        startPair();
        touch(MotionEvent.ACTION_MOVE, false, 101, 100, 301, 100);
        assertFalse(touch(MotionEvent.ACTION_POINTER_DOWN | (2 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                false, 101, 100, 301, 100, 200, 200));
        assertEquals(1, replayedTimes.size());
        assertEquals(0, cancellations);
    }

    @Test
    public void smallJitterDoesNotStartZoomAndBufferIsBounded() {
        startPair();
        for (int i = 0; i < 64; i++) {
            assertTrue(touch(MotionEvent.ACTION_MOVE, false, 100 + i % 2, 100, 300, 100));
        }
        assertEquals(64, replayedTimes.size());
        assertFalse(touch(MotionEvent.ACTION_MOVE, false, 100, 100, 300, 100));
        assertTrue(zoomClicks.isEmpty());
    }

    @Test
    public void inputModeChangeDiscardsPendingMotionAndCancelsMouseState() {
        startPair();
        touch(MotionEvent.ACTION_MOVE, false, 101, 100, 301, 100);
        handler.cancel();
        assertEquals(1, cancellations);
        assertTrue(replayedTimes.isEmpty());
        assertFalse(touch(MotionEvent.ACTION_DOWN, false, 120, 120));
    }
}
