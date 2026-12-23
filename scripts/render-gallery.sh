#!/usr/bin/env bash
# Render the actual gallery with Rune's local tooling, then probe the resulting pixels.
set -euo pipefail
cd "$(dirname "$0")/.."
export CARGO_BUILD_JOBS="${CARGO_BUILD_JOBS:-1}"
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$PWD/library/glass/target}"
out=${1:-build/gallery-checks}
mkdir -p "$out"
cargo build --locked --manifest-path library/glass/Cargo.toml --bin liquiddroid-glass
gallery="$CARGO_TARGET_DIR/debug/liquiddroid-glass"
for scene in light dark photo photo-dark glacier coast grid grid-frost grid-solid controls lists pickers \
    layers menu catalog loupe reading merging separated tuning mixer places library \
    sheet sheet-large alert alert-light rtl opaque full frosted actions action-menu submenu \
    choice-sheet accessory study study-clear; do
    "$gallery" --scene "$scene" --snap "$out/$scene.png" --settle --scale 1
done
"$gallery" --scene large-panes --snap "$out/large-panes.png" --settle --scale 3
"$gallery" --scene grid --scale 1 --script scripts/scenarios/contact.json \
    --frames 72 --fps 60 --strip "$out/contact.png" --crop 0,100,390,186 --every 3 --cols 4
"$gallery" --scene controls --scale 1 --script scripts/scenarios/controls.json \
    --frames 120 --fps 60 --strip "$out/lift.png" --crop 0,360,390,276 --every 10 --cols 3
python3 scripts/check-gallery.py "$out" --contact "$out/contact.png" --controls "$out/lift.png"
