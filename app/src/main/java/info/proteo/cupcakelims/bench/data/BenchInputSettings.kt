package info.proteo.cupcakelims.bench.data

import android.view.KeyEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class BenchConfigurableAction(
    val wireValue: String,
    val title: String,
    val trigger: BenchCommandTrigger?
) {
    DISABLED("disabled", "Disabled", null),
    PUSH_TO_TALK_TOGGLE("pushToTalkToggle", "Toggle Push-to-Talk", BenchCommandTrigger.PUSH_TO_TALK_TOGGLE),
    PUSH_TO_TALK_START("pushToTalkStart", "Start Listening", BenchCommandTrigger.PUSH_TO_TALK_START),
    PUSH_TO_TALK_STOP("pushToTalkStop", "Stop Listening", BenchCommandTrigger.PUSH_TO_TALK_STOP),
    NEXT_STEP("nextStep", "Next Step", BenchCommandTrigger.NEXT_STEP),
    PREVIOUS_STEP("previousStep", "Previous Step", BenchCommandTrigger.PREVIOUS_STEP),
    TOGGLE_TIMER("toggleTimer", "Start / Pause Timer", BenchCommandTrigger.TOGGLE_TIMER),
    CONFIRM("confirm", "Confirm Pending Action", BenchCommandTrigger.CONFIRM),
    CANCEL("cancel", "Cancel Pending Action", BenchCommandTrigger.CANCEL),
    TAKE_PHOTO("takePhoto", "Take Photo", BenchCommandTrigger.TAKE_PHOTO),
    LOG_BLE_READING("logBLEReading", "Log BLE Sensor Reading", BenchCommandTrigger.LOG_BLE_READING),
    CAPTURE_OCR("captureOCR", "Read Instrument Display (OCR)", BenchCommandTrigger.CAPTURE_OCR),
    TOGGLE_STEP_COMPLETE("toggleStepComplete", "Check Off Step", BenchCommandTrigger.TOGGLE_STEP_COMPLETE),
    MARK_REAGENT_DONE("markReagentDone", "Mark Next Reagent Done", BenchCommandTrigger.MARK_REAGENT_DONE),
    TOGGLE_FOCUS_MODE("toggleFocusMode", "Toggle Focus Mode", BenchCommandTrigger.TOGGLE_FOCUS_MODE);

    companion object {
        fun fromWireValue(value: String?): BenchConfigurableAction =
            entries.firstOrNull { it.wireValue == value } ?: DISABLED
    }
}

enum class BenchMediaButton(
    val wireValue: String,
    val title: String
) {
    TOGGLE_PLAY_PAUSE("togglePlayPause", "Play / Pause (Headset Hook)"),
    PLAY("play", "Play"),
    PAUSE("pause", "Pause / Stop"),
    NEXT_TRACK("nextTrack", "Next Track"),
    PREVIOUS_TRACK("previousTrack", "Previous Track");

    companion object {
        fun fromKeyCode(keyCode: Int): BenchMediaButton? = when (keyCode) {
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> TOGGLE_PLAY_PAUSE
            KeyEvent.KEYCODE_MEDIA_PLAY -> PLAY
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP -> PAUSE
            KeyEvent.KEYCODE_MEDIA_NEXT -> NEXT_TRACK
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> PREVIOUS_TRACK
            else -> null
        }
    }
}

enum class BenchRemappableKey(
    val wireValue: String,
    val shortLabel: String,
    val title: String,
    val keyCode: Int,
    val isFunctionKey: Boolean
) {
    PAGE_UP("pageUp", "PgUp", "Page Up", KeyEvent.KEYCODE_PAGE_UP, false),
    PAGE_DOWN("pageDown", "PgDn", "Page Down", KeyEvent.KEYCODE_PAGE_DOWN, false),
    LEFT_ARROW("leftArrow", "←", "Left Arrow", KeyEvent.KEYCODE_DPAD_LEFT, false),
    RIGHT_ARROW("rightArrow", "→", "Right Arrow", KeyEvent.KEYCODE_DPAD_RIGHT, false),
    F13("f13", "F13", "F13", KeyEvent.KEYCODE_F13, true),
    F14("f14", "F14", "F14", KeyEvent.KEYCODE_F14, true),
    F15("f15", "F15", "F15", KeyEvent.KEYCODE_F15, true),
    F16("f16", "F16", "F16", KeyEvent.KEYCODE_F16, true),
    F17("f17", "F17", "F17", KeyEvent.KEYCODE_F17, true),
    F18("f18", "F18", "F18", KeyEvent.KEYCODE_F18, true),
    F19("f19", "F19", "F19", KeyEvent.KEYCODE_F19, true),
    F20("f20", "F20", "F20", KeyEvent.KEYCODE_F20, true),
    F21("f21", "F21", "F21", KeyEvent.KEYCODE_F21, true),
    F22("f22", "F22", "F22", KeyEvent.KEYCODE_F22, true),
    F23("f23", "F23", "F23", KeyEvent.KEYCODE_F23, true),
    F24("f24", "F24", "F24", KeyEvent.KEYCODE_F24, true);

    val worksWhileTextFieldFocused: Boolean
        get() = isFunctionKey

    companion object {
        val navigationKeys: List<BenchRemappableKey> = entries.filter { !it.isFunctionKey }
        val functionKeys: List<BenchRemappableKey> = entries.filter { it.isFunctionKey }

        fun fromKeyCode(keyCode: Int): BenchRemappableKey? =
            entries.firstOrNull { it.keyCode == keyCode }
    }
}

enum class BenchGameControllerButton(
    val wireValue: String,
    val title: String,
    val keyCode: Int,
    val requiresGamepadSource: Boolean = false
) {
    BUTTON_A("buttonA", "Button A", KeyEvent.KEYCODE_BUTTON_A),
    BUTTON_B("buttonB", "Button B", KeyEvent.KEYCODE_BUTTON_B),
    BUTTON_X("buttonX", "Button X", KeyEvent.KEYCODE_BUTTON_X),
    BUTTON_Y("buttonY", "Button Y", KeyEvent.KEYCODE_BUTTON_Y),
    LEFT_SHOULDER("leftShoulder", "Left Shoulder (L1)", KeyEvent.KEYCODE_BUTTON_L1),
    RIGHT_SHOULDER("rightShoulder", "Right Shoulder (R1)", KeyEvent.KEYCODE_BUTTON_R1),
    DPAD_LEFT("dpadLeft", "D-Pad Left", KeyEvent.KEYCODE_DPAD_LEFT, requiresGamepadSource = true),
    DPAD_RIGHT("dpadRight", "D-Pad Right", KeyEvent.KEYCODE_DPAD_RIGHT, requiresGamepadSource = true);

    companion object {
        fun fromKeyCode(keyCode: Int, isGamepadSource: Boolean): BenchGameControllerButton? =
            entries.firstOrNull { button ->
                button.keyCode == keyCode && (!button.requiresGamepadSource || isGamepadSource)
            }
    }
}

@Serializable
enum class BenchShortcutModifier(
    val wireValue: String,
    val title: String,
    val shortPrefix: String
) {
    NONE("none", "No Modifier", ""),
    CONTROL("control", "Ctrl", "Ctrl+"),
    ALT("alt", "Alt", "Alt+");

    companion object {
        fun fromWireValue(value: String?): BenchShortcutModifier =
            entries.firstOrNull { it.wireValue == value } ?: NONE
    }
}

@Serializable
data class BenchShortcutBinding(
    val key: String,
    val modifier: BenchShortcutModifier = BenchShortcutModifier.NONE
) {
    val normalizedKey: String
        get() = key.trim().lowercase().firstOrNull()?.takeIf { it in 'a'..'z' }?.toString().orEmpty()

    val isDisabled: Boolean
        get() = normalizedKey.isEmpty()

    val keyCode: Int?
        get() {
            val ch = normalizedKey.firstOrNull() ?: return null
            return KeyEvent.KEYCODE_A + (ch - 'a')
        }

    val displayLabel: String
        get() = if (isDisabled) "Off" else "${modifier.shortPrefix}${normalizedKey.uppercase()}"

    fun matches(
        keyCode: Int,
        isCtrlPressed: Boolean,
        isAltPressed: Boolean,
        isMetaPressed: Boolean
    ): Boolean {
        if (isDisabled || isMetaPressed) return false
        if (this.keyCode != keyCode) return false
        return when (modifier) {
            BenchShortcutModifier.NONE -> !isCtrlPressed && !isAltPressed
            BenchShortcutModifier.CONTROL -> isCtrlPressed && !isAltPressed
            BenchShortcutModifier.ALT -> isAltPressed && !isCtrlPressed
        }
    }

    fun conflictsWith(other: BenchShortcutBinding): Boolean {
        if (isDisabled || other.isDisabled) return false
        return normalizedKey == other.normalizedKey && modifier == other.modifier
    }

    companion object {
        val AVAILABLE_KEYS: List<String> = listOf("") + ('a'..'z').map { it.toString() }
    }
}

@Serializable
data class BenchInputConfiguration(
    val mediaActions: Map<String, String> = defaultMediaActions(),
    val keyActions: Map<String, String> = defaultKeyActions(),
    val gameControllerActions: Map<String, String> = defaultGameControllerActions(),
    val singleKeyShortcutsEnabled: Boolean = true,
    val timerShortcut: BenchShortcutBinding = BenchShortcutBinding("t", BenchShortcutModifier.NONE),
    val confirmShortcut: BenchShortcutBinding = BenchShortcutBinding("c", BenchShortcutModifier.NONE)
) {
    fun actionFor(button: BenchMediaButton): BenchConfigurableAction =
        mediaActions[button.wireValue]?.let { BenchConfigurableAction.fromWireValue(it) }
            ?: BenchConfigurableAction.fromWireValue(defaultMediaActions()[button.wireValue])

    fun withAction(button: BenchMediaButton, action: BenchConfigurableAction): BenchInputConfiguration =
        copy(mediaActions = mediaActions + (button.wireValue to action.wireValue))

    fun actionFor(key: BenchRemappableKey): BenchConfigurableAction =
        keyActions[key.wireValue]?.let { BenchConfigurableAction.fromWireValue(it) }
            ?: BenchConfigurableAction.fromWireValue(defaultKeyActions()[key.wireValue])

    fun withAction(key: BenchRemappableKey, action: BenchConfigurableAction): BenchInputConfiguration =
        copy(keyActions = keyActions + (key.wireValue to action.wireValue))

    fun actionFor(button: BenchGameControllerButton): BenchConfigurableAction =
        gameControllerActions[button.wireValue]?.let { BenchConfigurableAction.fromWireValue(it) }
            ?: BenchConfigurableAction.fromWireValue(defaultGameControllerActions()[button.wireValue])

    fun withAction(button: BenchGameControllerButton, action: BenchConfigurableAction): BenchInputConfiguration =
        copy(gameControllerActions = gameControllerActions + (button.wireValue to action.wireValue))

    fun withTimerShortcut(binding: BenchShortcutBinding): BenchInputConfiguration? {
        val sanitized = binding.copy(key = binding.normalizedKey)
        if (sanitized.conflictsWith(confirmShortcut)) return null
        return copy(timerShortcut = sanitized)
    }

    fun withConfirmShortcut(binding: BenchShortcutBinding): BenchInputConfiguration? {
        val sanitized = binding.copy(key = binding.normalizedKey)
        if (sanitized.conflictsWith(timerShortcut)) return null
        return copy(confirmShortcut = sanitized)
    }

    val timerShortcutDisplay: String?
        get() = effectiveDisplay(timerShortcut)

    val confirmShortcutDisplay: String?
        get() = effectiveDisplay(confirmShortcut)

    private fun effectiveDisplay(binding: BenchShortcutBinding): String? {
        if (binding.isDisabled) return null
        if (binding.modifier == BenchShortcutModifier.NONE && !singleKeyShortcutsEnabled) return null
        return binding.displayLabel
    }

    private fun isShortcutActive(binding: BenchShortcutBinding): Boolean {
        if (binding.isDisabled) return false
        return binding.modifier != BenchShortcutModifier.NONE || singleKeyShortcutsEnabled
    }

    fun activeFunctionKeyBindings(): List<Pair<BenchRemappableKey, BenchConfigurableAction>> =
        BenchRemappableKey.functionKeys.mapNotNull { key ->
            val action = actionFor(key)
            if (action == BenchConfigurableAction.DISABLED) null else key to action
        }

    fun resolveMediaKeyCode(keyCode: Int): BenchCommandTrigger? {
        val button = BenchMediaButton.fromKeyCode(keyCode) ?: return null
        return actionFor(button).trigger
    }

    fun resolveKeyEvent(
        keyCode: Int,
        isCtrlPressed: Boolean = false,
        isAltPressed: Boolean = false,
        isMetaPressed: Boolean = false,
        isGamepadSource: Boolean = false,
        isTextFieldFocused: Boolean = false
    ): BenchCommandTrigger? {
        val remappableKey = BenchRemappableKey.fromKeyCode(keyCode)
        if (remappableKey != null && remappableKey.isFunctionKey) {
            return actionFor(remappableKey).trigger
        }

        val gamepadButton = BenchGameControllerButton.fromKeyCode(keyCode, isGamepadSource)
        if (gamepadButton != null) {
            if (gamepadButton.requiresGamepadSource && isTextFieldFocused) return null
            return actionFor(gamepadButton).trigger
        }

        if (isTextFieldFocused) return null

        if (remappableKey != null) {
            return actionFor(remappableKey).trigger
        }

        if (!isCtrlPressed && !isAltPressed && !isMetaPressed) {
            when (keyCode) {
                KeyEvent.KEYCODE_SPACE,
                KeyEvent.KEYCODE_ENTER -> return BenchCommandTrigger.PUSH_TO_TALK_TOGGLE
                KeyEvent.KEYCODE_ESCAPE -> return BenchCommandTrigger.CANCEL
            }
        }

        if (isShortcutActive(timerShortcut) &&
            timerShortcut.matches(keyCode, isCtrlPressed, isAltPressed, isMetaPressed)
        ) {
            return BenchCommandTrigger.TOGGLE_TIMER
        }
        if (isShortcutActive(confirmShortcut) &&
            confirmShortcut.matches(keyCode, isCtrlPressed, isAltPressed, isMetaPressed)
        ) {
            return BenchCommandTrigger.CONFIRM
        }

        return null
    }

    fun encodeToJson(): String = jsonCodec.encodeToString(this)

    companion object {
        private val jsonCodec = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }

        fun defaultMediaActions(): Map<String, String> = mapOf(
            BenchMediaButton.TOGGLE_PLAY_PAUSE.wireValue to BenchConfigurableAction.PUSH_TO_TALK_TOGGLE.wireValue,
            BenchMediaButton.PLAY.wireValue to BenchConfigurableAction.PUSH_TO_TALK_START.wireValue,
            BenchMediaButton.PAUSE.wireValue to BenchConfigurableAction.PUSH_TO_TALK_STOP.wireValue,
            BenchMediaButton.NEXT_TRACK.wireValue to BenchConfigurableAction.NEXT_STEP.wireValue,
            BenchMediaButton.PREVIOUS_TRACK.wireValue to BenchConfigurableAction.PREVIOUS_STEP.wireValue
        )

        fun defaultKeyActions(): Map<String, String> = mapOf(
            BenchRemappableKey.PAGE_UP.wireValue to BenchConfigurableAction.PREVIOUS_STEP.wireValue,
            BenchRemappableKey.PAGE_DOWN.wireValue to BenchConfigurableAction.NEXT_STEP.wireValue,
            BenchRemappableKey.LEFT_ARROW.wireValue to BenchConfigurableAction.DISABLED.wireValue,
            BenchRemappableKey.RIGHT_ARROW.wireValue to BenchConfigurableAction.DISABLED.wireValue,
            BenchRemappableKey.F13.wireValue to BenchConfigurableAction.PREVIOUS_STEP.wireValue,
            BenchRemappableKey.F14.wireValue to BenchConfigurableAction.PUSH_TO_TALK_TOGGLE.wireValue,
            BenchRemappableKey.F15.wireValue to BenchConfigurableAction.NEXT_STEP.wireValue,
            BenchRemappableKey.F16.wireValue to BenchConfigurableAction.TOGGLE_TIMER.wireValue,
            BenchRemappableKey.F17.wireValue to BenchConfigurableAction.CONFIRM.wireValue,
            BenchRemappableKey.F18.wireValue to BenchConfigurableAction.CANCEL.wireValue,
            BenchRemappableKey.F19.wireValue to BenchConfigurableAction.LOG_BLE_READING.wireValue,
            BenchRemappableKey.F20.wireValue to BenchConfigurableAction.CAPTURE_OCR.wireValue,
            BenchRemappableKey.F21.wireValue to BenchConfigurableAction.TOGGLE_STEP_COMPLETE.wireValue,
            BenchRemappableKey.F22.wireValue to BenchConfigurableAction.MARK_REAGENT_DONE.wireValue,
            BenchRemappableKey.F23.wireValue to BenchConfigurableAction.TOGGLE_FOCUS_MODE.wireValue,
            BenchRemappableKey.F24.wireValue to BenchConfigurableAction.DISABLED.wireValue
        )

        fun defaultGameControllerActions(): Map<String, String> = mapOf(
            BenchGameControllerButton.BUTTON_A.wireValue to BenchConfigurableAction.PUSH_TO_TALK_TOGGLE.wireValue,
            BenchGameControllerButton.BUTTON_B.wireValue to BenchConfigurableAction.CANCEL.wireValue,
            BenchGameControllerButton.BUTTON_X.wireValue to BenchConfigurableAction.TOGGLE_TIMER.wireValue,
            BenchGameControllerButton.BUTTON_Y.wireValue to BenchConfigurableAction.CONFIRM.wireValue,
            BenchGameControllerButton.LEFT_SHOULDER.wireValue to BenchConfigurableAction.PREVIOUS_STEP.wireValue,
            BenchGameControllerButton.RIGHT_SHOULDER.wireValue to BenchConfigurableAction.NEXT_STEP.wireValue,
            BenchGameControllerButton.DPAD_LEFT.wireValue to BenchConfigurableAction.PREVIOUS_STEP.wireValue,
            BenchGameControllerButton.DPAD_RIGHT.wireValue to BenchConfigurableAction.NEXT_STEP.wireValue
        )

        val DEFAULT = BenchInputConfiguration()

        fun decodeFromJson(raw: String?): BenchInputConfiguration {
            if (raw.isNullOrBlank()) return DEFAULT
            return runCatching { jsonCodec.decodeFromString<BenchInputConfiguration>(raw) }.getOrDefault(DEFAULT)
        }
    }
}

object AccessibleTapTargetMetrics {
    const val STANDARD_MINIMUM_DP = 48
    const val LARGER_MINIMUM_DP = 56
    const val BENCH_PRIMARY_STANDARD_HEIGHT_DP = 54
    const val BENCH_PRIMARY_LARGER_HEIGHT_DP = 64
    const val BENCH_STEP_STANDARD_SIZE_DP = 48
    const val BENCH_STEP_LARGER_SIZE_DP = 56

    fun minimumTouchDp(largerTargets: Boolean): Int =
        if (largerTargets) LARGER_MINIMUM_DP else STANDARD_MINIMUM_DP

    fun benchPrimaryControlHeightDp(largerTargets: Boolean): Int =
        if (largerTargets) BENCH_PRIMARY_LARGER_HEIGHT_DP else BENCH_PRIMARY_STANDARD_HEIGHT_DP

    fun benchStepButtonSizeDp(largerTargets: Boolean): Int =
        if (largerTargets) BENCH_STEP_LARGER_SIZE_DP else BENCH_STEP_STANDARD_SIZE_DP

    fun spacingDp(largerTargets: Boolean): Int =
        if (largerTargets) 12 else 8
}
