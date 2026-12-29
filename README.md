# QX Intelligence

An Android technical-analysis companion for manually supplied market closing prices.

## Current build

- Android app (Kotlin + Jetpack Compose), minimum Android 8.0 (API 26).
- Manual closing-price input and text/CSV file import.
- Two transparent, rule-based indicator groups:
  - Trend: EMA 9 vs EMA 21, MACD vs signal, and price vs EMA 21.
  - Momentum: RSI 14, five-period momentum, and price vs 20-period mean.
- RSI, EMA, MACD, Bollinger Bands and momentum values displayed.
- Local analysis history stored on the device (up to 100 entries).
- On-device OCR reads visible text and price labels from selected chart screenshots; detected numbers are not assumed to be candle closing prices.

## How to use

1. Install the debug APK from the latest successful GitHub Actions run.
2. Open the app and enter at least 30 positive closing prices, oldest to newest.
3. Keep all prices from the same instrument and timeframe.
4. Tap **Analyse market data**. Review the trend and momentum checks and indicator values.
5. To read screenshot text, choose a chart screenshot and tap **Read screenshot text**. Review the extracted text; OCR cannot reliably reconstruct 30 exact candle closes from a normal chart image.
6. Prior analyses are saved locally on the device.

CSV note: this initial version reads numeric values from a text/CSV file. For reliable results, import a file containing only one column of closing prices, with headers and other columns removed.

## What this app does not do

- It does not connect to Quotex or access private/internal Quotex signals.
- It does not fetch live market data.
- Screenshot OCR reads visible text only; it does not identify each candle's exact open/high/low/close values.
- The two analysis groups are deterministic technical-indicator rules, not two hosted AI models.
- It does not know whether a historical signal would have won; saved history is an analysis log, not a backtest.

These limits are deliberate: no fabricated live data, hidden signals, or guaranteed predictions.

## Build

The GitHub Actions workflow `.github/workflows/android-build.yml` builds a debug APK on pushes to `main` and uploads it as the `QX-Intelligence-debug` artifact.

## Risk

Technical indicators can be wrong, especially on short expiry products and volatile markets. This app is an educational analysis aid, not financial advice. Never risk money you cannot afford to lose.
