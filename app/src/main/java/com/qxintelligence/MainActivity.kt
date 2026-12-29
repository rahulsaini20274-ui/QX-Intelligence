package com.qxintelligence

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        QxScreenshotAppHolder.resolver = contentResolver
        setContent { QxScreenshotApp() }
    }
}

private data class CandleMark(val x: Int, val bullish: Boolean, val green: Int, val red: Int)
private data class SignalResult(val direction: String, val detail: String, val count: Int)

private fun isGreen(c: Int): Boolean {
    val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
    return g >= 105 && g > r * 1.35 && g > b * 1.12 && r < 150
}

private fun isRed(c: Int): Boolean {
    val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
    return r >= 145 && r > g * 1.35 && r > b * 1.25 && g < 155 && b < 155
}

/*
 * Screenshot-only heuristic for Quotex-style charts. It samples the chart panel,
 * groups coloured candle pixels by horizontal position, and evaluates the latest
 * 30 detected candle bodies/wicks. It is deliberately conservative: OCR text,
 * buttons and the price axis are excluded from the sampled panel.
 */
private fun analyseScreenshot(source: Bitmap): SignalResult {
    val scale = minOf(1.0, 1400.0 / source.width, 1100.0 / source.height)
    val bitmap = if (scale < 1.0) Bitmap.createScaledBitmap(
        source, (source.width * scale).toInt().coerceAtLeast(1),
        (source.height * scale).toInt().coerceAtLeast(1), true
    ) else source
    val w = bitmap.width
    val h = bitmap.height

    // Quotex mobile chart viewport: exclude browser/header and trade controls.
    // The candle plot is the central chart panel; keep the scan below its header
    // and above the asset/timer controls. These bounds are relative to the image.
    val left = (w * 0.015).toInt()
    val right = (w * 0.79).toInt()
    val top = (h * 0.36).toInt()
    val bottom = (h * 0.65).toInt()
    val green = IntArray(right - left)
    val red = IntArray(right - left)

    for (x in left until right) {
        for (y in top until bottom) {
            val pixel = bitmap.getPixel(x, y)
            if (isGreen(pixel)) green[x - left]++
            else if (isRed(pixel)) red[x - left]++
        }
    }

    data class Group(val start: Int, val end: Int, val g: Int, val r: Int)
    val groups = mutableListOf<Group>()
    var start = -1
    var last = -1
    var sumG = 0
    var sumR = 0
    for (i in green.indices) {
        val active = green[i] + red[i] >= 1
        if (active) {
            if (start < 0 || i - last > 3) {
                if (start >= 0) groups.add(Group(start, last, sumG, sumR))
                start = i; sumG = 0; sumR = 0
            }
            last = i
            sumG += green[i]; sumR += red[i]
        }
    }
    if (start >= 0) groups.add(Group(start, last, sumG, sumR))

    val candles = groups.filter {
        val width = it.end - it.start + 1
        width in 1..17 && it.g + it.r >= 3 &&
            maxOf(it.g, it.r).toDouble() / (it.g + it.r) >= 0.56
    }.map {
        CandleMark(it.start, it.g > it.r, it.g, it.r)
    }

    if (candles.size < 30) {
        return SignalResult(
            "NO CLEAR SIGNAL",
            "Only ${candles.size} candle-like marks were detected. Use a clean screenshot showing at least 30 complete candles, with chart colours clearly visible.",
            candles.size
        )
    }

    val last30 = candles.takeLast(30)
    val last10 = last30.takeLast(10)
    val bullish = last30.count { it.bullish }
    val recentBullish = last10.count { it.bullish }

    // Require agreement across the 30-candle sample and the most recent 10.
    val direction = when {
        bullish >= 19 && recentBullish >= 6 -> "UP"
        bullish <= 11 && recentBullish <= 4 -> "DOWN"
        else -> "NO CLEAR SIGNAL"
    }
    val detail = when (direction) {
        "UP" -> "30-candle bias: bullish ($bullish/30). Recent 10: $recentBullish/10 bullish."
        "DOWN" -> "30-candle bias: bearish ($bullish/30 bullish). Recent 10: $recentBullish/10 bullish."
        else -> "The last 30 candle colours do not show strong agreement. Avoid forcing a direction."
    }
    if (bitmap !== source) bitmap.recycle()
    return SignalResult(direction, detail, candles.size)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QxScreenshotApp() {
    var chartUri by remember { mutableStateOf<Uri?>(null) }
    var result by remember { mutableStateOf<SignalResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Upload a clear Quotex chart screenshot to analyse its latest 30 candles.") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        chartUri = uri
        result = null
        status = if (uri == null) "No screenshot selected." else "Screenshot loaded. Tap Analyse 30 Candles."
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold(topBar = { TopAppBar(title = { Text("QX Intelligence") }) }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Text("30-CANDLE SCREENSHOT ANALYSER", style = MaterialTheme.typography.titleMedium)
                Text("Upload one chart screenshot. QX will inspect candle-colour sequences and return a directional bias.")
                Button(
                    onClick = { picker.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy
                ) { Text(if (chartUri == null) "UPLOAD SCREENSHOT" else "CHANGE SCREENSHOT") }

                Text(status, style = MaterialTheme.typography.bodySmall)

                Button(
                    onClick = {
                        val uri = chartUri
                        if (uri == null) {
                            status = "Upload a screenshot first."
                        } else {
                            busy = true
                            result = null
                            try {
                                val bitmap = QxScreenshotAppHolder.resolver?.let { resolver ->
                                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                                }
                                if (bitmap == null) {
                                    status = "Could not read this image. Please select it again."
                                } else {
                                    result = analyseScreenshot(bitmap)
                                    if (!bitmap.isRecycled) bitmap.recycle()
                                    status = "Screenshot analysis complete."
                                }
                            } catch (e: Exception) {
                                status = "Image analysis failed: ${e.message ?: "unknown error"}"
                            } finally {
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = chartUri != null && !busy
                ) { Text(if (busy) "ANALYSING…" else "ANALYSE 30 CANDLES") }

                result?.let { signal ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("30-CANDLE RESULT", style = MaterialTheme.typography.labelLarge)
                            Text(
                                signal.direction,
                                style = MaterialTheme.typography.headlineLarge,
                                color = when (signal.direction) {
                                    "UP" -> MaterialTheme.colorScheme.tertiary
                                    "DOWN" -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(signal.detail, style = MaterialTheme.typography.bodyMedium)
                            Text("Detected candle-like marks: ${signal.count}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Text(
                    "Important: this first screenshot reader uses candle-colour pixel detection, not verified OHLC reconstruction. It can misread screenshots with unusual themes, overlays, compressed candles or different layouts. A 30-candle colour pattern is not a reliable guarantee of the next candle. Test in demo mode only.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

private object QxScreenshotAppHolder {
    var resolver: android.content.ContentResolver? = null
}
