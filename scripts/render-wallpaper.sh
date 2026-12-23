#!/usr/bin/env bash
# Export the native scene without any controls, for Compose's image layer.
set -eu
cd "$(dirname "$0")/.."
export CARGO_BUILD_JOBS="${CARGO_BUILD_JOBS:-1}"
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$PWD/library/glass/target}"
cargo build --locked --manifest-path library/glass/Cargo.toml --bin liquiddroid-glass
mkdir -p gallery/art
for tone in light dark; do
    "$CARGO_TARGET_DIR/debug/liquiddroid-glass" --scene "pearl-$tone" --settle --scale 3 \
        --snap "gallery/art/rune_pearl_$tone.png"
done
