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
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        QxScreenshotAppHolder.resolver = contentResolver
        setContent { QxScreenshotApp() }
    }
}

private data class CandleSample(
    val x: Int,
    val centerY: Float,
    val height: Int,
    val bullish: Boolean,
    val pixels: Int
)

private data class SignalResult(
    val direction: String,
    val strength: String,
    val detail: String,
    val detectedCount: Int,
    val bullishCount: Int
)

private data class CandleGroup(
    var start: Int,
    var end: Int,
    var green: Int = 0,
    var red: Int = 0,
    var top: Int = Int.MAX_VALUE,
    var bottom: Int = Int.MIN_VALUE,
    var pixels: Int = 0
) {
    fun add(x: Int, g: Int, r: Int, yTop: Int, yBottom: Int) {
        end = x
        green += g
        red += r
        top = minOf(top, yTop)
        bottom = maxOf(bottom, yBottom)
        pixels += g + r
    }
}

private fun isBullishPixel(pixel: Int): Boolean {
    val r = Color.red(pixel)
    val g = Color.green(pixel)
    val b = Color.blue(pixel)
    return g >= 95 && g > r * 1.30 && g > b * 1.10 && r < 170
}

private fun isBearishPixel(pixel: Int): Boolean {
    val r = Color.red(pixel)
    val g = Color.green(pixel)
    val b = Color.blue(pixel)
    return r >= 125 && r > g * 1.30 && r > b * 1.20 && g < 175 && b < 175
}

/*
 * Estimates short-term chart bias from a static screenshot. This is not a live
 * price feed and cannot know what the next 30 seconds will actually do.
 */
private fun analyseScreenshot(source: Bitmap): SignalResult {
    val scale = minOf(1.0, 1600.0 / source.width)
    val bitmap = if (scale < 1.0) {
        Bitmap.createScaledBitmap(
            source,
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1),
            true
        )
    } else source

    try {
        val w = bitmap.width
        val h = bitmap.height
        // Approximate mobile chart plot. Screenshots with different layouts may
        // need cropping/zooming so the candle chart fills most of the image.
        val left = (w * 0.02f).toInt().coerceAtLeast(0)
        val right = (w * 0.86f).toInt().coerceAtMost(w)
        val top = (h * 0.16f).toInt().coerceAtLeast(0)
        val bottom = (h * 0.76f).toInt().coerceAtMost(h)
        if (right - left < 40 || bottom - top < 40) {
            return SignalResult("WAIT", "NOT ENOUGH DATA", "The screenshot is too small to analyse. Upload a clear chart screenshot.", 0, 0)
        }

        val columnGreen = IntArray(right - left)
        val columnRed = IntArray(right - left)
        val columnTop = IntArray(right - left) { Int.MAX_VALUE }
        val columnBottom = IntArray(right - left) { Int.MIN_VALUE }

        for (x in left until right) {
            val index = x - left
            for (y in top until bottom) {
                val p = bitmap.getPixel(x, y)
                if (isBullishPixel(p)) {
                    columnGreen[index]++
                    columnTop[index] = minOf(columnTop[index], y)
                    columnBottom[index] = maxOf(columnBottom[index], y)
                } else if (isBearishPixel(p)) {
                    columnRed[index]++
                    columnTop[index] = minOf(columnTop[index], y)
                    columnBottom[index] = maxOf(columnBottom[index], y)
                }
            }
        }

        val groups = mutableListOf<CandleGroup>()
        var current: CandleGroup? = null
        var lastActive = -10
        for (i in columnGreen.indices) {
            val active = columnGreen[i] + columnRed[i] >= 1 &&
                columnTop[i] != Int.MAX_VALUE
            if (active) {
                val x = left + i
                if (current == null || x - lastActive > 2) {
                    current?.let { groups.add(it) }
                    current = CandleGroup(x, x)
                }
                current!!.add(
                    x, columnGreen[i], columnRed[i],
                    columnTop[i], columnBottom[i]
                )
                lastActive = x
            }
        }
        current?.let { groups.add(it) }

        val minPixels = maxOf(4, (bottom - top) / 180)
        val candles = groups.mapNotNull { group ->
            val width = group.end - group.start + 1
            val total = group.green + group.red
            val dominant = maxOf(group.green, group.red)
            if (width !in 1..22 || total < minPixels ||
                dominant.toFloat() / total.toFloat() < 0.58f ||
                group.top == Int.MAX_VALUE || group.bottom < group.top
            ) {
                null
            } else {
                CandleSample(
                    x = (group.start + group.end) / 2,
                    centerY = (group.top + group.bottom) / 2f,
                    height = maxOf(1, group.bottom - group.top + 1),
                    bullish = group.green > group.red,
                    pixels = total
                )
            }
        }

        if (candles.size < 8) {
            return SignalResult(
                "WAIT", "LOW DATA QUALITY",
                "Only ${candles.size} candle shapes were found. Zoom in on the chart, remove overlays if possible, and upload a clearer screenshot.",
                candles.size, candles.count { it.bullish }
            )
        }

        val recent = candles.takeLast(minOf(10, candles.size))
        val bullish = recent.count { it.bullish }
        val bearish = recent.size - bullish
        val heights = recent.map { it.height }.sorted()
        val medianHeight = heights[heights.size / 2].coerceAtLeast(3).toFloat()

        // Screen Y grows downward, so a falling Y coordinate means price is
        // generally moving upward. Normalise by candle height and sample count.
        val verticalMove = recent.first().centerY - recent.last().centerY
        val trendScore = (verticalMove / (medianHeight * recent.size * 0.65f))
            .coerceIn(-1f, 1f)
        val colourScore = (bullish - bearish).toFloat() / recent.size.toFloat()

        val lastThree = recent.takeLast(minOf(3, recent.size))
        val shortScore = (lastThree.count { it.bullish } -
            lastThree.count { !it.bullish }).toFloat() / lastThree.size.toFloat()

        val score = 0.50f * trendScore + 0.30f * colourScore + 0.20f * shortScore
        val direction = when {
            score >= 0.24f -> "UP"
            score <= -0.24f -> "DOWN"
            else -> "WAIT"
        }
        val strength = when {
            abs(score) >= 0.58f -> "STRONGER SETUP"
            abs(score) >= 0.36f -> "MODERATE SETUP"
            else -> "WEAK / MIXED"
        }
        val explanation = when (direction) {
            "UP" -> "Recent candle positions and colour momentum lean upward."
            "DOWN" -> "Recent candle positions and colour momentum lean downward."
            else -> "Recent trend and candle colours disagree or are too weak. No direction is selected."
        }

        return SignalResult(
            direction, strength,
            "$explanation Analysed ${recent.size} recent candle shapes; $bullish bullish and $bearish bearish.",
            candles.size, candles.count { it.bullish }
        )
    } finally {
        if (bitmap !== source && !bitmap.isRecycled) bitmap.recycle()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QxScreenshotApp() {
    var chartUri by remember { mutableStateOf<Uri?>(null) }
    var result by remember { mutableStateOf<SignalResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Upload a clear chart screenshot to estimate its short-term direction.") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        chartUri = uri
        result = null
        status = if (uri == null) "No screenshot selected." else "Screenshot loaded. Tap ANALYSE NEXT 30 SECONDS."
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold(topBar = { TopAppBar(title = { Text("QX Intelligence") }) }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("NEXT 30 SECONDS", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Upload one clear chart screenshot. The app estimates short-term UP or DOWN bias from recent candle position and momentum."
                )

                Button(
                    onClick = { picker.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy
                ) {
                    Text(if (chartUri == null) "UPLOAD CHART SCREENSHOT" else "CHANGE SCREENSHOT")
                }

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
                                    status = "Chart scan complete. This is an estimate, not a live-market guarantee."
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
                ) {
                    Text(if (busy) "ANALYSING…" else "ANALYSE NEXT 30 SECONDS")
                }

                result?.let { signal ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("ESTIMATED 30-SECOND BIAS", style = MaterialTheme.typography.labelLarge)
                            Text(
                                signal.direction,
                                style = MaterialTheme.typography.displaySmall,
                                color = when (signal.direction) {
                                    "UP" -> MaterialTheme.colorScheme.tertiary
                                    "DOWN" -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(signal.strength, style = MaterialTheme.typography.titleSmall)
                            Text(signal.detail, style = MaterialTheme.typography.bodyMedium)
                            Text("Candle shapes found: ${signal.detectedCount}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Text(
                    "HONEST LIMITATION: A screenshot is only one frozen moment. It cannot show live ticks or guarantee the next 30 seconds. This experimental visual estimate can misread chart themes, overlays, zoom and layouts. It is not a verified prediction model. Test on a demo account only.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

private object QxScreenshotAppHolder {
    var resolver: android.content.ContentResolver? = null
}
