# QX Intelligence

Android screenshot-based short-term chart-bias experiment for Quotex-style charts.

## Current workflow

1. Open the app and upload a clear chart screenshot.
2. Tap **ANALYSE NEXT 30 SECONDS**.
3. The app scans coloured candle-like marks in the chart area and estimates whether recent visible momentum leans **UP**, **DOWN**, or **WAIT**.
4. It reports a qualitative setup strength, not a win probability.

## Important limitations

This is an experimental visual heuristic, not a trained AI model, verified OHLC reconstruction, or live price feed. A static screenshot cannot reveal future ticks or establish what will happen in the next 30 seconds. The scan can misread different chart themes, overlays, compressed candles, zoom levels, and screenshot layouts. It does not access Quotex internals, and no direction is guaranteed.

Use demo mode only. Do not treat the output as a trade instruction or risk money based on it.

## Build

The GitHub Actions workflow `.github/workflows/android-build.yml` builds a debug APK on pushes to `main` and uploads it as the `QX-Intelligence-debug` artifact.
