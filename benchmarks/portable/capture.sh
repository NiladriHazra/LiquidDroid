#!/usr/bin/env bash
# Record one complete sample from the standalone, already installed benchmark.
set -euo pipefail
serial=${1:?Specify an adb device serial}
output=${2:?Specify an unused log filename}
paired=false
case "${3:-}" in
    --compare) paired=true ;;
    "") ;;
    *) echo "Unknown flag $3" >&2; exit 1 ;;
esac
package=dev.liquiddroid.bench
test ! -e "$output" || { echo "Refusing to overwrite $output" >&2; exit 1; }
device() { adb -s "$serial" "$@"; }
device shell am start --user 0 -S -W -n "$package/.BenchActivity" --ez compare "$paired" | grep "Status: ok" >/dev/null
pid=$(device shell pidof "$package" | tr -d '\r')
test -n "$pid"
tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT
sleep 9
for ((i=0; i<150; i++)); do
    device logcat -d --pid="$pid" -s RuneBench:I > "$tmp"
    if grep -q 'RuneBench: interrupted' "$tmp"; then
        echo "Interrupted run. No results saved." >&2
        exit 1
    fi
    if grep -q 'RuneBench: complete' "$tmp"; then
        device shell dumpsys window | grep 'mCurrentFocus=' | grep "$package/" >/dev/null || {
            echo "Lost benchmark focus. No results saved." >&2
            exit 1
        }
        if grep -q 'live=false' "$tmp"; then echo "Backdrop color check failed" >&2; exit 1; fi
        grep -q 'live=true' "$tmp" || { echo "Backdrop color check failed" >&2; exit 1; }
        if [[ $paired == true ]]; then
            python3 -B "$(dirname "$0")/paired.py" "$tmp"
        fi
        grep 'RuneBench:' "$tmp" | sed 's/^.*RuneBench: //' > "$output"
        cat "$output"
        exit 0
    fi
    sleep 1
done
echo "No complete benchmark from $serial" >&2
exit 1
