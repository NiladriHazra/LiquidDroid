#!/bin/sh
# Extract only the published consumer libraries. Keep the starter and Gradle wrapper intact.
set -eu
cd "$(dirname "$0")"
if [ -e vendor/liquiddroid ]; then
    echo "vendor/liquiddroid already exists. Move it aside before switching bundles." >&2
    exit 1
fi
mkdir -p build vendor
work=$(mktemp -d build/daypack.XXXXXX)
trap 'rm -rf "$work"' EXIT
url=https://github.com/NiladriHazra/LiquidDroid/releases/download/v0.4.0/LiquidDroid-Compose-arm64.zip
curl -fsSL --retry 2 "$url" -o "$work/compose.zip"
echo "277012fcf910d10a9f0464b7cd88f569f0080cdc916eefd00648336f01e1ee4a  $work/compose.zip" | shasum -a 256 -c -
unzip -q "$work/compose.zip" 'vendor/liquiddroid/*' -d "$work"
mv "$work/vendor/liquiddroid" vendor/
