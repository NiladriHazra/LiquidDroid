#!/bin/sh
# Serves only the local, built studio. No background login item or global install.
set -eu
cd "$(dirname "$0")"
exec python3 -B ./serve.py --open
