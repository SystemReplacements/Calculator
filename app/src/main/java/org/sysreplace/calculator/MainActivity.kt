package org.sysreplace.calculator

import android.content.Context
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.sysreplace.common.ActionSetting
import org.sysreplace.common.PrefChoice
import org.sysreplace.common.PrefSwitch
import org.sysreplace.common.Release
import org.sysreplace.common.SRActivity
import org.sysreplace.common.SRAppTheme
import org.sysreplace.common.SRSettings
import org.sysreplace.common.SettingsScreen
import org.sysreplace.common.SettingsSection
import java.math.RoundingMode

class MainActivity : SRActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SRAppTheme { App() } }
    }
}

/** Empty until the first public release; entries start from then on. */
private val CHANGELOG = emptyList<Release>()

@Composable
private fun App() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("calc", Context.MODE_PRIVATE) }
    val history = remember { mutableStateListOf<String>().apply { addAll(prefs.getString("history", "")!!.split('\n').filter { it.isNotBlank() }) } }
    var settings by rememberSaveable { mutableStateOf(false) }
    // The calculator stays composed under the settings screen, so the current sum survives a visit.
    Calculator(history) { settings = true }
    if (settings) SettingsScreen("Calculator", CHANGELOG, onBack = { settings = false }, dataSummary = "Deletes your calculation history and settings") {
        SettingsSection("Calculator", "History, vibration, decimal places") {
            PrefSwitch("calc_save_history", false, "Keep history", "Remember past calculations after closing the app")
            ActionSetting("Clear history", if (history.isEmpty()) "History is empty" else if (history.size == 1) "1 calculation" else "${history.size} calculations", enabled = history.isNotEmpty()) {
                history.clear(); prefs.edit().remove("history").apply()
            }
            PrefSwitch("calc_haptic", false, "Vibrate on key press")
            PrefChoice("calc_decimals", "auto", "Decimal places",
                listOf("auto" to "Automatic", "2" to "2", "4" to "4", "6" to "6", "10" to "10"))
        }
    }
}

/** A result as text, rounded to the chosen number of decimal places. */
private fun formatResult(v: java.math.BigDecimal): String =
    SRSettings.string("calc_decimals", "auto").toIntOrNull()?.let { Evaluator.format(v.setScale(it, RoundingMode.HALF_UP)) } ?: Evaluator.format(v)

private val KEYS = listOf(
    listOf("C", "( )", "%", "÷"),
    listOf("7", "8", "9", "×"),
    listOf("4", "5", "6", "−"),
    listOf("1", "2", "3", "+"),
    listOf("0", ".", "⌫", "="),
)
private val OPS = setOf("÷", "×", "−", "+", "%", "^")

@Composable
private fun Calculator(history: SnapshotStateList<String>, openSettings: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val prefs = remember { ctx.getSharedPreferences("calc", Context.MODE_PRIVATE) }
    var expr by rememberSaveable { mutableStateOf("") }
    var justEvaluated by rememberSaveable { mutableStateOf(false) }
    val preview = remember(expr) {
        if (expr.isEmpty() || expr.none { it.toString() in OPS || it == '√' }) "" else runCatching { formatResult(Evaluator.eval(expr)) }.getOrDefault("")
    }
    var error by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(history.size) { if (history.isNotEmpty()) listState.scrollToItem(history.size - 1) }

    fun press(k: String) {
        if (SRSettings.bool("calc_haptic", false)) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        error = null
        when (k) {
            "C" -> { expr = ""; justEvaluated = false }
            "⌫" -> { expr = expr.dropLast(1); justEvaluated = false }
            "=" -> runCatching { formatResult(Evaluator.eval(expr)) }
                .onSuccess { r ->
                    history.add("$expr = $r"); while (history.size > 50) history.removeAt(0)
                    if (SRSettings.bool("calc_save_history", false)) prefs.edit().putString("history", history.joinToString("\n")).apply()
                    else prefs.edit().remove("history").apply()
                    expr = r; justEvaluated = true
                }
                .onFailure { error = it.message ?: "Error" }
            "( )" -> {
                val open = expr.count { it == '(' } - expr.count { it == ')' }
                val last = expr.lastOrNull()
                expr += if (open > 0 && last != null && (last.isDigit() || last == ')' || last == '%')) ")" else {
                    if (last != null && (last.isDigit() || last == ')')) "×(" else "("
                }
                justEvaluated = false
            }
            else -> {
                if (justEvaluated && k !in OPS) expr = ""
                if (k in OPS && k != "−" && expr.isNotEmpty() && expr.last().toString() in OPS && expr.last() != '%') expr = expr.dropLast(1)
                expr += k
                justEvaluated = false
            }
        }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        // Keys are 1.3 times as wide as tall, but never taller than fits: in landscape (tablets) the
        // keypad gets at most about 60 % of the height, so all five rows stay on screen.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.safeDrawingPadding().padding(12.dp)) {
        val keyH = minOf((maxWidth - 24.dp) / 4 / 1.3f, (maxHeight * 0.62f - 40.dp) / 5)
        Column {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = openSettings) { Icon(Icons.Outlined.Settings, "Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
                items(history) { h ->
                    Text(
                        h, textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp), style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            Text(
                expr.ifEmpty { "0" }, fontSize = if (expr.length > 14) 32.sp else 48.sp, textAlign = TextAlign.End, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(), fontWeight = FontWeight.Light,
            )
            Text(
                error ?: preview, color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 22.sp, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), maxLines = 1,
            )
            KEYS.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { k -> Key(k, Modifier.weight(1f).height(keyH)) { press(k) } }
                }
                androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
            }
        }
        }
    }
}

@Composable
private fun Key(k: String, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (k) {
        "=" -> cs.primary to cs.onPrimary
        "C" -> cs.secondaryContainer to cs.onSecondaryContainer
        in OPS, "( )", "√", "⌫" -> cs.primaryContainer to cs.onPrimaryContainer
        else -> cs.surfaceContainerHigh to cs.onSurface
    }
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(16.dp), color = bg, contentColor = fg) {
        Box(contentAlignment = Alignment.Center) { Text(k, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = if (bg == Color.Unspecified) fg else fg) }
    }
}
