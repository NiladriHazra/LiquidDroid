#!/usr/bin/env bash
# Record one complete sample from the standalone, already installed benchmark.
set -euo pipefail
serial=${1:?Specify an adb device serial}
output=${2:?Specify an unused log filename}
package=dev.runedroid.bench
test ! -e "$output" || { echo "Refusing to overwrite $output" >&2; exit 1; }
device() { adb -s "$serial" "$@"; }
device shell am start -S -W -n "$package/.BenchActivity" | grep -q "Status: ok"
pid=$(device shell pidof "$package" | tr -d '\r')
test -n "$pid"
tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT
sleep 9
for ((i=0; i<45; i++)); do
    device logcat -d --pid="$pid" -s RuneBench:I > "$tmp"
    if grep -q 'tint frames=' "$tmp"; then
        grep -q 'live=true' "$tmp" || { echo "Backdrop color check failed" >&2; exit 1; }
        grep 'RuneBench:' "$tmp" | sed 's/^.*RuneBench: //' > "$output"
        cat "$output"
        exit 0
    fi
    sleep 1
done
echo "No complete benchmark from $serial" >&2
exit 1
