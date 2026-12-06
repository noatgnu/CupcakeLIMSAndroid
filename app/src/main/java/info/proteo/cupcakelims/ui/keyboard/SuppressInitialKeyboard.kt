package info.proteo.cupcakelims.ui.keyboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

@Stable
class KeyboardSuppressionState {
    internal var suppressed by mutableStateOf(true)
        private set

    fun suppressUntilNextTouch() {
        suppressed = true
    }

    internal fun onUserTouch() {
        suppressed = false
    }
}

val LocalKeyboardSuppression = compositionLocalOf { KeyboardSuppressionState() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuppressInitialKeyboard(content: @Composable () -> Unit) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val suppression = remember { KeyboardSuppressionState() }
    val imeVisible = WindowInsets.isImeVisible

    LaunchedEffect(imeVisible, suppression.suppressed) {
        if (imeVisible && suppression.suppressed) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    CompositionLocalProvider(LocalKeyboardSuppression provides suppression) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            suppression.onUserTouch()
                        }
                    }
                }
        ) {
            content()
        }
    }
}
