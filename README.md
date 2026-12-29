# QX Intelligence

Android screenshot-first chart-analysis companion for Quotex-style candle charts.

## Current implementation

- Kotlin + Jetpack Compose Android app; minimum Android 8.0 (API 26).
- Select a chart screenshot from the phone gallery.
- Pixel-colour heuristic scans the left chart panel, groups green/red candle-like marks, and evaluates the latest 30 detected marks.
- Returns UP, DOWN, or NO CLEAR SIGNAL. A conservative threshold requires broad agreement across all 30 marks and the most recent 10.
- No manual closing-price entry is required in this workflow.

## How to use

1. Open the app and tap **UPLOAD SCREENSHOT**.
2. Select a clear screenshot with the chart visible and at least 30 complete candles.
3. Tap **ANALYSE 30 CANDLES**.
4. Read the directional bias.

## Important limitations

This is a first-pass screenshot reader, not a trained vision model or a verified OHLC reconstruction system. It infers candle-like marks from green/red pixel clusters in a typical mobile Quotex chart panel. Different chart themes, overlays, compressed candles, browser layouts, zoom levels or screenshot dimensions can cause incorrect detections. The app does not access Quotex internals or live prices and cannot guarantee the next candle direction.

Use demo mode while testing. Treat the output as an experimental chart-pattern bias, not a trade instruction. No short-term binary-options prediction is guaranteed.

## Build

The GitHub Actions workflow `.github/workflows/android-build.yml` builds a debug APK on pushes to `main` and uploads it as the `QX-Intelligence-debug` artifact.
