package com.linbox.core.input

import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
/** Browser-host compatibility hooks for input services not owned by the Ansui shell. */
fun Modifier.keyboardAware(
    value: () -> String,
    onValue: (String) -> Unit,
    singleLine: Boolean = true,
    onEnter: (() -> Unit)? = null
): Modifier = composed { this }

/** Mouse pointer state is inert in the standalone Ansui browser host. */
object MouseController {
    var position: Offset = Offset(-5000f, -5000f)
        private set
    var pressed: Boolean = false
        private set
    var boundsWidth: Float = 0f
        private set
    var boundsHeight: Float = 0f
        private set
    fun setBounds(width: Float, height: Float) { boundsWidth = width; boundsHeight = height }
    fun update(x: Float, y: Float) { position = Offset(x, y) }
    fun press(down: Boolean) { pressed = down }
}

/** Compose hit-region tracking is not used by Ansui's chassis-owned input path. */
fun Modifier.desktopInputHitRegion(circle: Boolean = false): Modifier = composed { this }

/** Browser owns the Android IME through the active WebView. */
object VirtualKeyboardController {
    fun hide() {}
}
