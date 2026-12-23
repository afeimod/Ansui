package com.linbox.apps.browser

import android.view.KeyEvent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun BrowserChassisKeyMappingDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE) }
    val controls = listOf(
        2 to "左", 3 to "上", 4 to "右", 5 to "下",
        6 to "A", 7 to "B", 8 to "X", 9 to "Y", 10 to "L", 14 to "R",
        12 to "−", 13 to "+"
    )
    var selected by remember { mutableIntStateOf(6) }
    var revision by remember { mutableIntStateOf(0) }
    val choices = remember { browserChassisKeyChoices() }
    val current = prefs.getInt("browser.key.$selected", browserChassisDefault(selected))
    BrowserDialog(onDismissRequest = onDismiss) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                Modifier.widthIn(max = 520.dp).fillMaxWidth(.92f).heightIn(max = maxHeight - 24.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("虚拟按键映射", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text("完成") }
                    }
                    Text("这些是机身和现有触控按键发送给网页的电脑键盘键位。", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        controls.forEach { (control, label) ->
                            TextButton(onClick = { selected = control }) {
                                Text(label, color = if (selected == control) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                    Text("当前：${browserKeyLabel(current)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        choices.forEach { (code, label) ->
                            TextButton(
                                onClick = {
                                    prefs.edit().putInt("browser.key.$selected", code).apply()
                                    revision++
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (code == current) "✓  $label" else label, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
    }
    @Suppress("UNUSED_VARIABLE")
    val keepStateAlive = revision
}

private fun browserChassisKeyChoices(): List<Pair<Int, String>> = buildList {
    for (code in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z) add(code to ('A'.code + code - KeyEvent.KEYCODE_A).toChar().toString())
    for (code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) add(code to ('0'.code + code - KeyEvent.KEYCODE_0).toChar().toString())
    add(KeyEvent.KEYCODE_DPAD_LEFT to "←")
    add(KeyEvent.KEYCODE_DPAD_UP to "↑")
    add(KeyEvent.KEYCODE_DPAD_RIGHT to "→")
    add(KeyEvent.KEYCODE_DPAD_DOWN to "↓")
    add(KeyEvent.KEYCODE_SPACE to "Space")
    add(KeyEvent.KEYCODE_ENTER to "Enter")
    add(KeyEvent.KEYCODE_TAB to "Tab")
    add(KeyEvent.KEYCODE_ESCAPE to "Esc")
    add(KeyEvent.KEYCODE_SHIFT_LEFT to "Shift")
    add(KeyEvent.KEYCODE_CTRL_LEFT to "Ctrl")
    add(KeyEvent.KEYCODE_ALT_LEFT to "Alt")
    add(KeyEvent.KEYCODE_DEL to "Backspace")
    add(KeyEvent.KEYCODE_F1 to "F1")
    add(KeyEvent.KEYCODE_F2 to "F2")
    add(KeyEvent.KEYCODE_F3 to "F3")
    add(KeyEvent.KEYCODE_F4 to "F4")
    add(KeyEvent.KEYCODE_F5 to "F5")
    add(KeyEvent.KEYCODE_F6 to "F6")
    add(KeyEvent.KEYCODE_F7 to "F7")
    add(KeyEvent.KEYCODE_F8 to "F8")
    add(KeyEvent.KEYCODE_F9 to "F9")
    add(KeyEvent.KEYCODE_F10 to "F10")
    add(KeyEvent.KEYCODE_F11 to "F11")
    add(KeyEvent.KEYCODE_F12 to "F12")
}

private fun browserKeyLabel(code: Int): String = when (code) {
    KeyEvent.KEYCODE_DPAD_LEFT -> "←"
    KeyEvent.KEYCODE_DPAD_UP -> "↑"
    KeyEvent.KEYCODE_DPAD_RIGHT -> "→"
    KeyEvent.KEYCODE_DPAD_DOWN -> "↓"
    KeyEvent.KEYCODE_SPACE -> "Space"
    KeyEvent.KEYCODE_ENTER -> "Enter"
    KeyEvent.KEYCODE_TAB -> "Tab"
    KeyEvent.KEYCODE_ESCAPE -> "Esc"
    KeyEvent.KEYCODE_SHIFT_LEFT -> "Shift"
    KeyEvent.KEYCODE_CTRL_LEFT -> "Ctrl"
    KeyEvent.KEYCODE_ALT_LEFT -> "Alt"
    KeyEvent.KEYCODE_DEL -> "Backspace"
    else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
}

private fun browserChassisDefault(control: Int): Int = when (control) {
    2 -> KeyEvent.KEYCODE_DPAD_LEFT
    3 -> KeyEvent.KEYCODE_DPAD_UP
    4 -> KeyEvent.KEYCODE_DPAD_RIGHT
    5 -> KeyEvent.KEYCODE_DPAD_DOWN
    6 -> KeyEvent.KEYCODE_J
    7 -> KeyEvent.KEYCODE_K
    8 -> KeyEvent.KEYCODE_L
    9 -> KeyEvent.KEYCODE_U
    10 -> KeyEvent.KEYCODE_I
    14 -> KeyEvent.KEYCODE_O
    12 -> KeyEvent.KEYCODE_ESCAPE
    13 -> KeyEvent.KEYCODE_TAB
    else -> KeyEvent.KEYCODE_UNKNOWN
}
