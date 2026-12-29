package com.qxintelligence

import android.content.Context
import android.net.Uri
import android.os.Bundle
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { QxApp(applicationContext) }
    }
}

private data class Snapshot(
    val time: String, val bias: String, val rsi: Double, val ema9: Double,
    val ema21: Double, val macd: Double, val upper: Double, val lower: Double,
    val momentum: Double, val trendScore: Int, val momentumScore: Int, val count: Int
)

private fun ema(values: List<Double>, period: Int): List<Double> {
    val k = 2.0 / (period + 1.0)
    val out = mutableListOf(values.first())
    for (i in 1 until values.size) out.add(values[i] * k + out.last() * (1.0 - k))
    return out
}

private fun analyse(raw: String): Snapshot? {
    val values = raw.split(",", ";", " ", "\n", "\r", "\t")
        .mapNotNull { it.trim().toDoubleOrNull() }
    if (values.size < 30 || values.any { !it.isFinite() || it <= 0.0 }) return null
    val e9 = ema(values, 9).last()
    val e21 = ema(values, 21).last()
    val e12 = ema(values, 12)
    val e26 = ema(values, 26)
    val macdSeries = e12.zip(e26) { a, b -> a - b }
    val macd = macdSeries.last()
    val signal = ema(macdSeries, 9).last()
    val diffs = values.zipWithNext { a, b -> b - a }.takeLast(14)
    val avgGain = diffs.map { if (it > 0) it else 0.0 }.average()
    val avgLoss = diffs.map { if (it < 0) -it else 0.0 }.average()
    val rsi = if (avgLoss == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + avgGain / avgLoss)
    val window = values.takeLast(20)
    val mean = window.average()
    val sd = sqrt(window.map { (it - mean) * (it - mean) }.average())
    val upper = mean + 2.0 * sd
    val lower = mean - 2.0 * sd
    val momentum = (values.last() / values[values.size - 6] - 1.0) * 100.0
    val trendScore = listOf(e9 > e21, macd > signal, values.last() > e21).count { it }
    val momentumScore = listOf(rsi > 50.0, momentum > 0.0, values.last() > mean).count { it }
    val bias = when {
        trendScore >= 2 && momentumScore >= 2 -> "Bullish setup"
        trendScore <= 1 && momentumScore <= 1 -> "Bearish setup"
        else -> "Mixed / wait for clarity"
    }
    return Snapshot(
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date()),
        bias, rsi, e9, e21, macd, upper, lower, momentum, trendScore, momentumScore, values.size
    )
}

private fun loadHistory(context: Context): List<Snapshot> {
    val raw = context.getSharedPreferences("qx_intelligence", Context.MODE_PRIVATE)
        .getString("history", "[]") ?: "[]"
    return try {
        val a = JSONArray(raw)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Snapshot(o.getString("time"), o.getString("bias"), o.getDouble("rsi"),
                o.getDouble("ema9"), o.getDouble("ema21"), o.getDouble("macd"),
                o.getDouble("upper"), o.getDouble("lower"), o.getDouble("momentum"),
                o.getInt("trend"), o.getInt("momentumScore"), o.getInt("count"))
        }
    } catch (_: Exception) { emptyList() }
}

private fun saveHistory(context: Context, history: List<Snapshot>) {
    val a = JSONArray()
    history.forEach { s ->
        a.put(JSONObject().put("time", s.time).put("bias", s.bias).put("rsi", s.rsi)
            .put("ema9", s.ema9).put("ema21", s.ema21).put("macd", s.macd)
            .put("upper", s.upper).put("lower", s.lower).put("momentum", s.momentum)
            .put("trend", s.trendScore).put("momentumScore", s.momentumScore).put("count", s.count))
    }
    context.getSharedPreferences("qx_intelligence", Context.MODE_PRIVATE).edit()
        .putString("history", a.toString()).apply()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QxApp(context: Context) {
    var input by remember { mutableStateOf("") }
    var timeframe by remember { mutableStateOf("1 minute") }
    var chartUri by remember { mutableStateOf<Uri?>(null) }
    var ocrText by remember { mutableStateOf("") }
    var readingScreenshot by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Paste closing prices or import a CSV file to begin.") }
    var current by remember { mutableStateOf<Snapshot?>(null) }
    var history by remember { mutableStateOf(loadHistory(context)) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { chartUri = it }
    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                input = text
                status = "CSV/text file loaded. Check the values before analysis."
            } catch (e: Exception) { status = "Could not read this file: " + (e.message ?: "unknown error") }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold(topBar = { TopAppBar(title = { Text("QX Intelligence") }) }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Chart analysis workspace", style = MaterialTheme.typography.headlineSmall)
                Text("Two independent rule-based engines compare trend and momentum. They are not two external AI models.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { imagePicker.launch("image/*") }) { Text("Choose chart screenshot") }
                    OutlinedButton(onClick = { csvPicker.launch("text/*") }) { Text("Import CSV") }
                }
                Text(if (chartUri == null) "No screenshot selected." else "Screenshot selected.")
                if (chartUri != null) {
                    Button(
                        enabled = !readingScreenshot,
                        onClick = {
                            readingScreenshot = true
                            ocrText = ""
                            try {
                                val image = InputImage.fromFilePath(context, chartUri!!)
                                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                                recognizer.process(image)
                                    .addOnSuccessListener { result ->
                                        ocrText = result.text
                                        status = if (result.text.isBlank()) "No readable text found. Try a clearer screenshot with the price scale visible." else "Screenshot text extracted. Check it carefully; detected numbers are not automatically treated as candle closes."
                                        readingScreenshot = false
                                        recognizer.close()
                                    }
                                    .addOnFailureListener { error ->
                                        status = "Screenshot reading failed: " + (error.message ?: "unknown error")
                                        readingScreenshot = false
                                        recognizer.close()
                                    }
                            } catch (error: Exception) {
                                status = "Could not open screenshot: " + (error.message ?: "unknown error")
                                readingScreenshot = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (readingScreenshot) "Reading screenshot…" else "Read screenshot text") }
                }
                if (ocrText.isNotBlank()) {
                    Text("Text found in screenshot", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = ocrText,
                        onValueChange = { ocrText = it },
                        readOnly = true,
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("OCR can read visible labels and price text, but it cannot reliably reconstruct 30 exact candle closing prices from a normal chart screenshot. Verify values before analysis.", style = MaterialTheme.typography.bodySmall)
                }
                Text("Chart timeframe", style = MaterialTheme.typography.labelLarge)
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                    OutlinedTextField(value = timeframe, onValueChange = {}, readOnly = true,
                        label = { Text("Timeframe") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        listOf("5 seconds", "15 seconds", "30 seconds", "1 minute", "5 minutes", "15 minutes", "1 hour").forEach {
                            DropdownMenuItem(text = { Text(it) }, onClick = { timeframe = it; expanded = false })
                        }
                    }
                }
                OutlinedTextField(
                    value = input, onValueChange = { input = it },
                    label = { Text("Closing prices — oldest to newest") },
                    placeholder = { Text("100.2, 100.4, 100.1, ...") },
                    minLines = 5, modifier = Modifier.fillMaxWidth()
                )
                Text("Enter at least 30 numeric closing prices. Commas, spaces or line breaks are accepted. A CSV should contain a close-price column; remove headers and other columns if needed.", style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    val s = analyse(input)
                    if (s == null) {
                        status = "Not enough valid data. Enter at least 30 positive closing prices."
                        current = null
                    } else {
                        current = s
                        val tagged = s.copy(time = s.time + " · " + timeframe)
                        history = (listOf(tagged) + history).take(100)
                        saveHistory(context, history)
                        status = "Analysis saved to history."
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Analyse market data") }

                if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
                current?.let { s ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("Current analysis", style = MaterialTheme.typography.titleLarge)
                            Text(s.bias, style = MaterialTheme.typography.headlineSmall)
                            Text("Trend engine: " + s.trendScore + "/3 bullish checks")
                            Text("Momentum engine: " + s.momentumScore + "/3 bullish checks")
                            HorizontalDivider()
                            Text("RSI (14): " + fmt(s.rsi, 1))
                            Text("EMA 9: " + fmt(s.ema9, 5))
                            Text("EMA 21: " + fmt(s.ema21, 5))
                            Text("MACD: " + fmt(s.macd, 6))
                            Text("Bollinger upper: " + fmt(s.upper, 5))
                            Text("Bollinger lower: " + fmt(s.lower, 5))
                            Text("5-period momentum: " + fmt(s.momentum, 3) + "%")
                            Text("Data points: " + s.count)
                            Text("Interpretation: bullish/bearish labels describe indicator alignment only, not the next candle's direction. Wait for confirmation; avoid trading when signals conflict.")
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Saved analysis history", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { history = emptyList(); saveHistory(context, history) }) { Text("Clear") }
                }
                if (history.isEmpty()) Text("No saved analyses yet.")
                history.forEach { s ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(s.bias, style = MaterialTheme.typography.titleMedium)
                            Text(s.time)
                            Text("RSI " + fmt(s.rsi, 1) + " · trend " + s.trendScore + "/3 · momentum " + s.momentumScore + "/3")
                        }
                    }
                }
                Text("Important limitations", style = MaterialTheme.typography.titleMedium)
                Text("This build calculates indicators from closing prices you provide. It can use on-device text recognition to read visible screenshot labels and prices, but it cannot reliably reconstruct exact historical candle closes from chart pixels. It does not connect to Quotex, fetch live prices, or use external AI services. Historical entries record past analysis, not verified trade outcomes. No signal is guaranteed; binary options carry a high risk of loss.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

private fun fmt(value: Double, digits: Int): String = String.format(Locale.US, "%." + digits + "f", value)
