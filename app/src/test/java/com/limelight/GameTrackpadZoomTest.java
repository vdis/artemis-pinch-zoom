package com.limelight;

import android.view.KeyEvent;

import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.KeyboardPacket;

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
@Config(sdk = 33, manifest = Config.NONE)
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
}
