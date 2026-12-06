package info.proteo.cupcakelims.session.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import info.proteo.cupcakelims.session.data.CalculatorHistoryEntry
import info.proteo.cupcakelims.session.data.encodeCalculatorHistory
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

private enum class CalculatorMode { STANDARD, SCIENTIFIC }
private enum class AngleMode { DEG, RAD }

private fun applyBinary(op: String, a: Double, b: Double): Double = when (op) {
    "+" -> a + b
    "-" -> a - b
    "*" -> a * b
    "/" -> if (b == 0.0) Double.NaN else a / b
    "^" -> a.pow(b)
    else -> b
}

private fun factorial(value: Double): Double {
    val n = value.toInt()
    if (n < 0 || value != n.toDouble()) return Double.NaN
    var result = 1.0
    for (i in 2..n) result *= i
    return result
}

private fun applyUnary(op: String, value: Double, angleMode: AngleMode): Double {
    val radians = if (angleMode == AngleMode.DEG) Math.toRadians(value) else value
    fun fromRadians(rad: Double) = if (angleMode == AngleMode.DEG) Math.toDegrees(rad) else rad
    return when (op) {
        "sqrt" -> sqrt(value)
        "square" -> value * value
        "cube" -> value * value * value
        "reciprocal" -> 1.0 / value
        "abs" -> abs(value)
        "log10" -> log10(value)
        "log2" -> ln(value) / ln(2.0)
        "ln" -> ln(value)
        "exp" -> exp(value)
        "factorial" -> factorial(value)
        "sin" -> sin(radians)
        "cos" -> cos(radians)
        "tan" -> tan(radians)
        "asin" -> fromRadians(asin(value))
        "acos" -> fromRadians(acos(value))
        "atan" -> fromRadians(atan(value))
        else -> value
    }
}

private fun formatResult(value: Double): String {
    if (value.isNaN()) return "Error"
    if (value == value.toLong().toDouble() && abs(value) < 1e15) return value.toLong().toString()
    return value.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalculatorAnnotationDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var display by remember { mutableStateOf("0") }
    var firstOperand by remember { mutableStateOf<Double?>(null) }
    var pendingOp by remember { mutableStateOf<String?>(null) }
    var justEvaluated by remember { mutableStateOf(false) }
    var memory by remember { mutableDoubleStateOf(0.0) }
    var mode by remember { mutableStateOf(CalculatorMode.STANDARD) }
    var angleMode by remember { mutableStateOf(AngleMode.DEG) }
    var menuExpanded by remember { mutableStateOf(false) }
    val history = remember { mutableStateListOf<CalculatorHistoryEntry>() }

    fun currentValue(): Double = display.toDoubleOrNull() ?: 0.0

    fun inputDigit(digit: String) {
        if (justEvaluated) {
            display = digit
            justEvaluated = false
        } else {
            display = if (display == "0") digit else display + digit
        }
    }

    fun inputDecimal() {
        if (justEvaluated) {
            display = "0."
            justEvaluated = false
        } else if (!display.contains(".")) {
            display += "."
        }
    }

    fun clearAll() {
        display = "0"
        firstOperand = null
        pendingOp = null
        justEvaluated = false
    }

    fun clearEntry() {
        display = "0"
    }

    fun backspace() {
        display = if (display.length <= 1 || (display.length == 2 && display.startsWith("-"))) "0" else display.dropLast(1)
    }

    fun applyPendingIfNeeded() {
        val op = pendingOp
        val first = firstOperand
        if (op != null && first != null) {
            val result = applyBinary(op, first, currentValue())
            history.add(CalculatorHistoryEntry(inputPromptFirstValue = first, inputPromptSecondValue = currentValue(), operation = op, result = result))
            display = formatResult(result)
        }
    }

    fun onBinaryOp(op: String) {
        applyPendingIfNeeded()
        firstOperand = display.toDoubleOrNull() ?: 0.0
        pendingOp = op
        justEvaluated = false
        display = "0"
    }

    fun onEquals() {
        val op = pendingOp
        val first = firstOperand
        if (op != null && first != null) {
            val second = currentValue()
            val result = applyBinary(op, first, second)
            history.add(CalculatorHistoryEntry(inputPromptFirstValue = first, inputPromptSecondValue = second, operation = op, result = result))
            display = formatResult(result)
        }
        pendingOp = null
        firstOperand = null
        justEvaluated = true
    }

    fun onUnaryOp(op: String) {
        val value = currentValue()
        val result = applyUnary(op, value, angleMode)
        history.add(CalculatorHistoryEntry(inputPromptFirstValue = value, inputPromptSecondValue = 0.0, operation = op, result = result))
        display = formatResult(result)
        justEvaluated = true
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text("Calculator") },
                    navigationIcon = { TextButton(onClick = onDismiss) { Text("Cancel") } },
                    actions = {
                        TextButton(onClick = { menuExpanded = true }) { Text(if (mode == CalculatorMode.STANDARD) "Standard" else "Scientific") }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(text = { Text("Standard") }, onClick = { mode = CalculatorMode.STANDARD; menuExpanded = false })
                            DropdownMenuItem(text = { Text("Scientific") }, onClick = { mode = CalculatorMode.SCIENTIFIC; menuExpanded = false })
                        }
                        TextButton(
                            onClick = { angleMode = if (angleMode == AngleMode.DEG) AngleMode.RAD else AngleMode.DEG },
                            enabled = mode == CalculatorMode.SCIENTIFIC
                        ) { Text(if (angleMode == AngleMode.DEG) "DEG" else "RAD") }
                        TextButton(onClick = { onSave(encodeCalculatorHistory(history)) }, enabled = history.isNotEmpty()) { Text("Save") }
                    }
                )
            }
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                Text(
                    display,
                    style = MaterialTheme.typography.displaySmall,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    CalcButton("MC", Modifier.weight(1f)) { memory = 0.0 }
                    CalcButton("MR", Modifier.weight(1f)) { display = formatResult(memory); justEvaluated = true }
                    CalcButton("M+", Modifier.weight(1f)) { memory += currentValue() }
                    CalcButton("M-", Modifier.weight(1f)) { memory -= currentValue() }
                    CalcButton("MS", Modifier.weight(1f)) { memory = currentValue() }
                }

                if (mode == CalculatorMode.SCIENTIFIC) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                        CalcButton("sin", Modifier.weight(1f)) { onUnaryOp("sin") }
                        CalcButton("cos", Modifier.weight(1f)) { onUnaryOp("cos") }
                        CalcButton("tan", Modifier.weight(1f)) { onUnaryOp("tan") }
                        CalcButton("ln", Modifier.weight(1f)) { onUnaryOp("ln") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                        CalcButton("sin⁻¹", Modifier.weight(1f)) { onUnaryOp("asin") }
                        CalcButton("cos⁻¹", Modifier.weight(1f)) { onUnaryOp("acos") }
                        CalcButton("tan⁻¹", Modifier.weight(1f)) { onUnaryOp("atan") }
                        CalcButton("eˣ", Modifier.weight(1f)) { onUnaryOp("exp") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                        CalcButton("x!", Modifier.weight(1f)) { onUnaryOp("factorial") }
                        CalcButton("x³", Modifier.weight(1f)) { onUnaryOp("cube") }
                        CalcButton("π", Modifier.weight(1f)) { display = formatResult(Math.PI); justEvaluated = true }
                        CalcButton("xʸ", Modifier.weight(1f)) { onBinaryOp("^") }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    CalcButton("log₂", Modifier.weight(1f)) { onUnaryOp("log2") }
                    CalcButton("log", Modifier.weight(1f)) { onUnaryOp("log10") }
                    CalcButton("√", Modifier.weight(1f)) { onUnaryOp("sqrt") }
                    if (mode == CalculatorMode.STANDARD) CalcButton("x²", Modifier.weight(1f)) { onUnaryOp("square") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    CalcButton("|x|", Modifier.weight(1f)) { onUnaryOp("abs") }
                    CalcButton("1/x", Modifier.weight(1f)) { onUnaryOp("reciprocal") }
                    CalcButton("CE", Modifier.weight(1f)) { clearEntry() }
                    CalcButton("C", Modifier.weight(1f)) { clearAll() }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    CalcButton("7", Modifier.weight(1f)) { inputDigit("7") }
                    CalcButton("8", Modifier.weight(1f)) { inputDigit("8") }
                    CalcButton("9", Modifier.weight(1f)) { inputDigit("9") }
                    CalcButton("÷", Modifier.weight(1f)) { onBinaryOp("/") }
                    CalcButton("⌫", Modifier.weight(1f)) { backspace() }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    CalcButton("4", Modifier.weight(1f)) { inputDigit("4") }
                    CalcButton("5", Modifier.weight(1f)) { inputDigit("5") }
                    CalcButton("6", Modifier.weight(1f)) { inputDigit("6") }
                    CalcButton("×", Modifier.weight(1f)) { onBinaryOp("*") }
                    CalcButton("", Modifier.weight(1f), enabled = false) {}
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    CalcButton("1", Modifier.weight(1f)) { inputDigit("1") }
                    CalcButton("2", Modifier.weight(1f)) { inputDigit("2") }
                    CalcButton("3", Modifier.weight(1f)) { inputDigit("3") }
                    CalcButton("−", Modifier.weight(1f)) { onBinaryOp("-") }
                    CalcButton("", Modifier.weight(1f), enabled = false) {}
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    CalcButton("0", Modifier.weight(1f)) { inputDigit("0") }
                    CalcButton(".", Modifier.weight(1f)) { inputDecimal() }
                    CalcButton("=", Modifier.weight(1f)) { onEquals() }
                    CalcButton("+", Modifier.weight(1f)) { onBinaryOp("+") }
                    CalcButton("", Modifier.weight(1f), enabled = false) {}
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text("History (${history.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 4.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(history.reversed()) { entry ->
                        Text(
                            "${formatResult(entry.inputPromptFirstValue)} ${entry.operation} ${formatResult(entry.inputPromptSecondValue)} = ${formatResult(entry.result)}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalcButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    if (label.isEmpty()) {
        OutlinedButton(onClick = {}, modifier = modifier.aspectRatio(1.4f), enabled = false) { Text("") }
    } else {
        Button(onClick = onClick, modifier = modifier.aspectRatio(1.4f), enabled = enabled) { Text(label) }
    }
}
