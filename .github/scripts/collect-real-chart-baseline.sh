#!/usr/bin/env bash
set -Eeuo pipefail

report="app/build/reports/real-chart-baseline.txt"
mkdir -p "$(dirname "$report")"

# Capture only logs emitted by the instrumentation test during this run.
adb logcat -c

set +e
./gradlew --no-daemon connectedDebugAndroidTest
test_status=$?
set -e

if [[ "$test_status" -ne 0 ]]; then
  echo "Real-chart instrumentation test failed; preserving its exit code."
  exit "$test_status"
fi

# Export the report from a dedicated logcat tag. This avoids run-as/package
# visibility assumptions and keeps the report available after instrumentation.
adb logcat -d -v raw -s CHARTROO_BASELINE:I > "$report"

if ! grep -Fxq "CHARTROO_REAL_CHART_BASELINE_BEGIN" "$report"; then
  echo "ERROR: Baseline start marker was not found in instrumentation logs."
  exit 1
fi
if ! grep -Fxq "CHARTROO_REAL_CHART_BASELINE_END" "$report"; then
  echo "ERROR: Baseline end marker was not found in instrumentation logs."
  exit 1
fi

source_count="$(grep -c '^SOURCE=' "$report" || true)"
candle_count="$(grep -c '^CANDLE_VISION ' "$report" || true)"
guard_count="$(grep -c '^CHART_GUARD ' "$report" || true)"

if [[ "$source_count" -ne 4 || "$candle_count" -ne 4 || "$guard_count" -ne 4 ]]; then
  echo "ERROR: Incomplete baseline report (sources=$source_count, candle_results=$candle_count, chart_guards=$guard_count)."
  exit 1
fi

for image in \
  "BTCUSDT.P_2026-11-27_20-20-30.png" \
  "BTCUSDT.P_2026-12-25_13-47-43.png" \
  "BTCUSDT.P_2026-12-25_14-04-12.png" \
  "btc_chart_test.png"; do
  if ! grep -Fqx "SOURCE=$image FORMAT=PNG" "$report"; then
    echo "ERROR: Baseline report is missing $image."
    exit 1
  fi
done

echo "Validated real-chart baseline report:"
wc -c "$report"
cat "$report"
