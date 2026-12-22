package info.proteo.cupcakelims.bench.data

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchInputSettingsTest {

    @Test
    fun `default media buttons resolve expected triggers`() {
        val config = BenchInputConfiguration.DEFAULT

        assertEquals(BenchMediaButton.TOGGLE_PLAY_PAUSE, BenchMediaButtonTrigger.resolveMediaButton(KeyEvent.KEYCODE_HEADSETHOOK))
        assertEquals(BenchMediaButton.TOGGLE_PLAY_PAUSE, BenchMediaButtonTrigger.resolveMediaButton(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(BenchMediaButton.PLAY, BenchMediaButtonTrigger.resolveMediaButton(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(BenchMediaButton.PAUSE, BenchMediaButtonTrigger.resolveMediaButton(KeyEvent.KEYCODE_MEDIA_PAUSE))
        assertEquals(BenchMediaButton.PAUSE, BenchMediaButtonTrigger.resolveMediaButton(KeyEvent.KEYCODE_MEDIA_STOP))
        assertEquals(BenchMediaButton.NEXT_TRACK, BenchMediaButtonTrigger.resolveMediaButton(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(BenchMediaButton.PREVIOUS_TRACK, BenchMediaButtonTrigger.resolveMediaButton(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        assertNull(BenchMediaButtonTrigger.resolveMediaButton(KeyEvent.KEYCODE_VOLUME_UP))

        assertEquals(BenchCommandTrigger.PUSH_TO_TALK_TOGGLE, config.resolveMediaKeyCode(KeyEvent.KEYCODE_HEADSETHOOK))
        assertEquals(BenchCommandTrigger.PUSH_TO_TALK_TOGGLE, config.resolveMediaKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(BenchCommandTrigger.PUSH_TO_TALK_START, config.resolveMediaKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(BenchCommandTrigger.PUSH_TO_TALK_STOP, config.resolveMediaKeyCode(KeyEvent.KEYCODE_MEDIA_PAUSE))
        assertEquals(BenchCommandTrigger.PUSH_TO_TALK_STOP, config.resolveMediaKeyCode(KeyEvent.KEYCODE_MEDIA_STOP))
        assertEquals(BenchCommandTrigger.NEXT_STEP, config.resolveMediaKeyCode(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(BenchCommandTrigger.PREVIOUS_STEP, config.resolveMediaKeyCode(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
    }

    @Test
    fun `remapped media buttons support BLE, OCR, and disabled actions`() {
        val config = BenchInputConfiguration.DEFAULT
            .withAction(BenchMediaButton.TOGGLE_PLAY_PAUSE, BenchConfigurableAction.LOG_BLE_READING)
            .withAction(BenchMediaButton.NEXT_TRACK, BenchConfigurableAction.CAPTURE_OCR)
            .withAction(BenchMediaButton.PREVIOUS_TRACK, BenchConfigurableAction.DISABLED)

        assertEquals(BenchCommandTrigger.LOG_BLE_READING, config.resolveMediaKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(BenchCommandTrigger.CAPTURE_OCR, config.resolveMediaKeyCode(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertNull(config.resolveMediaKeyCode(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
    }

    @Test
    fun `navigation keys respect text field focus, arrows default to disabled, and F13 through F24 bypass focus`() {
        val defaults = BenchInputConfiguration.DEFAULT

        assertEquals(BenchCommandTrigger.PREVIOUS_STEP, defaults.resolveKeyEvent(KeyEvent.KEYCODE_PAGE_UP, isTextFieldFocused = false))
        assertEquals(BenchCommandTrigger.NEXT_STEP, defaults.resolveKeyEvent(KeyEvent.KEYCODE_PAGE_DOWN, isTextFieldFocused = false))
        assertNull(defaults.resolveKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT, isTextFieldFocused = false))
        assertNull(defaults.resolveKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isTextFieldFocused = false))
        assertNull(defaults.resolveKeyEvent(KeyEvent.KEYCODE_PAGE_DOWN, isTextFieldFocused = true))

        assertEquals(BenchCommandTrigger.PREVIOUS_STEP, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F13, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.PUSH_TO_TALK_TOGGLE, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F14, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.NEXT_STEP, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F15, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.TOGGLE_TIMER, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F16, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.CONFIRM, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F17, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.CANCEL, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F18, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.LOG_BLE_READING, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F19, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.CAPTURE_OCR, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F20, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.TOGGLE_STEP_COMPLETE, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F21, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.MARK_REAGENT_DONE, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F22, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.TOGGLE_FOCUS_MODE, defaults.resolveKeyEvent(KeyEvent.KEYCODE_F23, isTextFieldFocused = true))
        assertNull(defaults.resolveKeyEvent(KeyEvent.KEYCODE_F24, isTextFieldFocused = false))
        assertEquals(11, defaults.activeFunctionKeyBindings().size)

        val remapped = defaults
            .withAction(BenchRemappableKey.RIGHT_ARROW, BenchConfigurableAction.NEXT_STEP)
            .withAction(BenchRemappableKey.F24, BenchConfigurableAction.CONFIRM)
            .withAction(BenchRemappableKey.F13, BenchConfigurableAction.DISABLED)

        assertEquals(BenchCommandTrigger.NEXT_STEP, remapped.resolveKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isTextFieldFocused = false))
        assertNull(remapped.resolveKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isTextFieldFocused = true))
        assertEquals(BenchCommandTrigger.CONFIRM, remapped.resolveKeyEvent(KeyEvent.KEYCODE_F24, isTextFieldFocused = true))
        assertNull(remapped.resolveKeyEvent(KeyEvent.KEYCODE_F13, isTextFieldFocused = false))
    }

    @Test
    fun `game controller buttons and gamepad d-pad resolve independently from keyboard arrows`() {
        val config = BenchInputConfiguration.DEFAULT
            .withAction(BenchGameControllerButton.BUTTON_A, BenchConfigurableAction.CAPTURE_OCR)
            .withAction(BenchGameControllerButton.RIGHT_SHOULDER, BenchConfigurableAction.LOG_BLE_READING)
            .withAction(BenchGameControllerButton.DPAD_RIGHT, BenchConfigurableAction.TOGGLE_TIMER)
            .withAction(BenchRemappableKey.RIGHT_ARROW, BenchConfigurableAction.NEXT_STEP)

        assertEquals(
            BenchCommandTrigger.CAPTURE_OCR,
            config.resolveKeyEvent(KeyEvent.KEYCODE_BUTTON_A, isGamepadSource = true, isTextFieldFocused = true)
        )
        assertEquals(
            BenchCommandTrigger.LOG_BLE_READING,
            config.resolveKeyEvent(KeyEvent.KEYCODE_BUTTON_R1, isGamepadSource = true, isTextFieldFocused = false)
        )
        assertEquals(
            BenchCommandTrigger.TOGGLE_TIMER,
            config.resolveKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isGamepadSource = true, isTextFieldFocused = false)
        )
        assertEquals(
            BenchCommandTrigger.NEXT_STEP,
            config.resolveKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isGamepadSource = false, isTextFieldFocused = false)
        )
        assertNull(
            config.resolveKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isGamepadSource = true, isTextFieldFocused = true)
        )
    }

    @Test
    fun `single-key shortcuts can be disabled, remapped with modifiers, and reject conflicts`() {
        val defaults = BenchInputConfiguration.DEFAULT
        assertEquals(BenchCommandTrigger.TOGGLE_TIMER, defaults.resolveKeyEvent(KeyEvent.KEYCODE_T))
        assertEquals(BenchCommandTrigger.CONFIRM, defaults.resolveKeyEvent(KeyEvent.KEYCODE_C))
        assertNull(defaults.resolveKeyEvent(KeyEvent.KEYCODE_T, isMetaPressed = true))

        val disabled = defaults.copy(singleKeyShortcutsEnabled = false)
        assertNull(disabled.resolveKeyEvent(KeyEvent.KEYCODE_T))
        assertNull(disabled.resolveKeyEvent(KeyEvent.KEYCODE_C))
        assertNull(disabled.timerShortcutDisplay)
        assertNull(disabled.confirmShortcutDisplay)

        val remappedWhileSingleKeyOff = disabled
            .withTimerShortcut(BenchShortcutBinding("m", BenchShortcutModifier.CONTROL))
            ?.withConfirmShortcut(BenchShortcutBinding("k", BenchShortcutModifier.ALT))
        assertNotNull(remappedWhileSingleKeyOff)
        val active = remappedWhileSingleKeyOff!!

        assertNull(active.resolveKeyEvent(KeyEvent.KEYCODE_M))
        assertEquals(
            BenchCommandTrigger.TOGGLE_TIMER,
            active.resolveKeyEvent(KeyEvent.KEYCODE_M, isCtrlPressed = true)
        )
        assertNull(active.resolveKeyEvent(KeyEvent.KEYCODE_M, isCtrlPressed = true, isMetaPressed = true))
        assertEquals(
            BenchCommandTrigger.CONFIRM,
            active.resolveKeyEvent(KeyEvent.KEYCODE_K, isAltPressed = true)
        )
        assertEquals("Ctrl+M", active.timerShortcutDisplay)
        assertEquals("Alt+K", active.confirmShortcutDisplay)

        assertNull(active.withConfirmShortcut(BenchShortcutBinding("m", BenchShortcutModifier.CONTROL)))
        assertNull(active.withTimerShortcut(BenchShortcutBinding("k", BenchShortcutModifier.ALT)))

        val bothOff = active
            .withTimerShortcut(BenchShortcutBinding("", BenchShortcutModifier.NONE))
            ?.withConfirmShortcut(BenchShortcutBinding("", BenchShortcutModifier.NONE))
        assertNotNull(bothOff)
        assertTrue(bothOff!!.timerShortcut.isDisabled)
        assertTrue(bothOff.confirmShortcut.isDisabled)
        assertFalse(bothOff.timerShortcut.conflictsWith(bothOff.confirmShortcut))
    }

    @Test
    fun `json encoding round-trips all custom bindings`() {
        val original = BenchInputConfiguration.DEFAULT
            .withAction(BenchMediaButton.NEXT_TRACK, BenchConfigurableAction.TAKE_PHOTO)
            .withAction(BenchRemappableKey.PAGE_DOWN, BenchConfigurableAction.TOGGLE_TIMER)
            .withAction(BenchRemappableKey.F18, BenchConfigurableAction.LOG_BLE_READING)
            .withAction(BenchGameControllerButton.BUTTON_Y, BenchConfigurableAction.CAPTURE_OCR)
            .copy(singleKeyShortcutsEnabled = false)
            .withTimerShortcut(BenchShortcutBinding("r", BenchShortcutModifier.CONTROL))!!
            .withConfirmShortcut(BenchShortcutBinding("y", BenchShortcutModifier.ALT))!!

        val encoded = original.encodeToJson()
        val decoded = BenchInputConfiguration.decodeFromJson(encoded)

        assertEquals(original, decoded)
        assertEquals(BenchInputConfiguration.DEFAULT, BenchInputConfiguration.decodeFromJson("not valid json"))
    }

    @Test
    fun `accessible tap target metrics expand when larger targets are enabled`() {
        assertEquals(48, AccessibleTapTargetMetrics.minimumTouchDp(false))
        assertEquals(56, AccessibleTapTargetMetrics.minimumTouchDp(true))
        assertEquals(54, AccessibleTapTargetMetrics.benchPrimaryControlHeightDp(false))
        assertEquals(64, AccessibleTapTargetMetrics.benchPrimaryControlHeightDp(true))
        assertEquals(48, AccessibleTapTargetMetrics.benchStepButtonSizeDp(false))
        assertEquals(56, AccessibleTapTargetMetrics.benchStepButtonSizeDp(true))
        assertTrue(AccessibleTapTargetMetrics.spacingDp(true) > AccessibleTapTargetMetrics.spacingDp(false))
    }
}
