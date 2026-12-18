package com.limelight;

import android.view.KeyEvent;
import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;

import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.binding.input.touch.TouchContext;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.preferences.PreferenceConfiguration;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE, shadows = com.limelight.shadows.ShadowMoonBridge.class)
public class GameTrackpadZoomTest {
    private static final short CTRL = (short) 0x80A2;
    private Game game;
    private NvConnection connection;
    private Method zoom;

    @Before
    public void setUp() throws Exception {
        game = new Game();
        connection = mock(NvConnection.class);
        KeyboardTranslator translator = mock(KeyboardTranslator.class);
        when(translator.translate(KeyEvent.KEYCODE_CTRL_LEFT, 0, -1)).thenReturn(CTRL);
        setField("conn", connection);
        setField("keyboardTranslator", translator);
        zoom = Game.class.getDeclaredMethod("sendTrackpadZoom", int.class);
        zoom.setAccessible(true);
    }

    private void setField(String name, Object value) throws Exception {
        Field field = Game.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(game, value);
    }

    @Test
    public void ctrlWrapsWheelInOrderAndRetainsOtherModifiers() throws Exception {
        setField("modifierFlags", (int) KeyboardPacket.MODIFIER_SHIFT);
        zoom.invoke(game, 2);
        InOrder order = inOrder(connection);
        order.verify(connection).sendKeyboardInput(CTRL, KeyboardPacket.KEY_DOWN,
                (byte) (KeyboardPacket.MODIFIER_CTRL | KeyboardPacket.MODIFIER_SHIFT), (byte) 0);
        order.verify(connection).sendMouseScroll((byte) 2);
        order.verify(connection).sendKeyboardInput(CTRL, KeyboardPacket.KEY_UP,
                KeyboardPacket.MODIFIER_SHIFT, (byte) 0);
        verifyNoMoreInteractions(connection);
    }

    @Test
    public void ctrlAlreadyHeldByUserIsNotReleasedOrPressed() throws Exception {
        setField("modifierFlags", (int) KeyboardPacket.MODIFIER_CTRL);
        zoom.invoke(game, -1);
        verify(connection).sendMouseScroll((byte) -1);
        verifyNoMoreInteractions(connection);
    }

    @Test
    public void wheelFailureStillReleasesSynthesizedCtrl() throws Exception {
        RuntimeException failure = new RuntimeException("simulated transport failure");
        doThrow(failure).when(connection).sendMouseScroll((byte) 1);
        try {
            zoom.invoke(game, 1);
            fail("Expected the simulated failure");
        } catch (InvocationTargetException exception) {
            assertSame(failure, exception.getCause());
        }
        verify(connection).sendKeyboardInput(CTRL, KeyboardPacket.KEY_UP, (byte) 0, (byte) 0);
    }

    private TouchContext naturalTrackpad(int xPercent, int yPercent) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        SharedPreferences stored = context.getSharedPreferences("natural-trackpad-test", Context.MODE_PRIVATE);
        stored.edit().clear()
                .putInt("seekbar_trackpad_sensitivity_x", xPercent)
                .putInt("seekbar_trackpad_sensitivity_y", yPercent)
                // The similarly named legacy sliders must not override natural mode.
                .putInt("seekbar_touchpad_sensitivity_opacity", 10)
                .putInt("seekbar_touchpad_sensitivity_y_opacity", 200)
                .putBoolean("checkbox_trackpad_swap_axis", true)
                .commit();
        PreferenceConfiguration preferences = PreferenceConfiguration.readPreferences(context, stored);
        setField("prefConfig", preferences);
        Method applyMode = Game.class.getDeclaredMethod("applyMouseMode", int.class);
        applyMode.setAccessible(true);
        applyMode.invoke(game, 2);
        Field contexts = Game.class.getDeclaredField("touchContextMap");
        contexts.setAccessible(true);
        TouchContext primary = ((TouchContext[]) contexts.get(game))[0];
        primary.setPointerCount(1);
        primary.touchDownEvent(0, 0, 0, true);
        return primary;
    }

    @Test
    public void naturalModeUsesIndependentTouchscreenAxisSensitivity() throws Exception {
        TouchContext primary = naturalTrackpad(200, 50);
        primary.touchMoveEvent(8, 0, 10);
        primary.touchMoveEvent(8, 8, 20);
        InOrder order = inOrder(connection);
        order.verify(connection).sendMouseMove((short) 16, (short) 0);
        order.verify(connection).sendMouseMove((short) 0, (short) 4);
        verifyNoMoreInteractions(connection);
    }

    @Test
    public void naturalModeKeepsDefaultSpeedAndDoesNotUsePhysicalAxisSwap() throws Exception {
        TouchContext primary = naturalTrackpad(100, 100);
        primary.touchMoveEvent(8, 0, 10);
        primary.touchMoveEvent(8, 8, 20);
        verify(connection).sendMouseMove((short) 8, (short) 0);
        verify(connection).sendMouseMove((short) 0, (short) 8);
        verifyNoMoreInteractions(connection);
    }

    @Test
    public void naturalModeAlsoAppliesSensitivityToTwoFingerScrolling() throws Exception {
        naturalTrackpad(200, 50);
        Field contexts = Game.class.getDeclaredField("touchContextMap");
        contexts.setAccessible(true);
        TouchContext secondary = ((TouchContext[]) contexts.get(game))[1];
        secondary.setPointerCount(2);
        secondary.touchDownEvent(0, 0, 0, true);
        secondary.touchMoveEvent(0, 32, 10);
        // A vertical movement must remain vertical and use Y's 50%, not X's 200%.
        verify(connection).sendMouseHighResScroll(org.mockito.ArgumentMatchers.shortThat(value -> value > 0 && value < 100));
        verify(connection, never()).sendMouseHighResHScroll(anyShort());
        verify(connection, never()).sendMouseMove(anyShort(), anyShort());
    }

    @Test
    public void storedNegativeSensitivityReversesBothMouseAxes() throws Exception {
        TouchContext primary = naturalTrackpad(-100, -50);
        primary.touchMoveEvent(8, 0, 10);
        primary.touchMoveEvent(8, 8, 20);
        verify(connection).sendMouseMove((short) -8, (short) 0);
        verify(connection).sendMouseMove((short) 0, (short) -4);
        verifyNoMoreInteractions(connection);
    }

    @Test
    public void storedZeroSensitivityStopsOnlyItsAxis() throws Exception {
        TouchContext primary = naturalTrackpad(0, 100);
        primary.touchMoveEvent(8, 0, 10);
        primary.touchMoveEvent(8, 8, 20);
        verify(connection).sendMouseMove((short) 0, (short) 8);
        verifyNoMoreInteractions(connection);
    }

    @Test
    public void storedNegativeSensitivityReversesScrollDirection() throws Exception {
        naturalTrackpad(100, -100);
        Field contexts = Game.class.getDeclaredField("touchContextMap");
        contexts.setAccessible(true);
        TouchContext secondary = ((TouchContext[]) contexts.get(game))[1];
        secondary.setPointerCount(2);
        secondary.touchDownEvent(0, 0, 0, true);
        secondary.touchMoveEvent(0, 32, 10);
        verify(connection).sendMouseHighResScroll(org.mockito.ArgumentMatchers.shortThat(value -> value < 0));
        verify(connection, never()).sendMouseHighResHScroll(anyShort());
    }
}
