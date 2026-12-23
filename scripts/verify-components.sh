#!/usr/bin/env bash
# Run tests on the build host with the same native contact field as Android.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 21 installation}"
export LIQUID_TEST_PATH="$PWD/build/test-native"
mkdir -p "$LIQUID_TEST_PATH"
source_dir=dependencies/compose/glasmio-glass/src/main/cpp
test -f "$source_dir/liquid_menu_sdf.cpp" || {
    echo "Initialize the Compose dependency with git submodule update --init --recursive" >&2
    exit 1
}
case "$(uname -s)" in
    Darwin) jni=darwin; linker=-dynamiclib; extension=dylib ;;
    Linux) jni=linux; linker=-shared; extension=so ;;
    *) echo "This host check supports macOS and Linux" >&2; exit 1 ;;
esac
"${CXX:-c++}" -std=c++17 -O3 -fPIC -fno-math-errno -ffp-contract=off -fvisibility=hidden \
    "$linker" -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/$jni" \
    "$source_dir/liquid_menu_sdf.cpp" -o "$LIQUID_TEST_PATH/libglasmio_liquid_menu_sdf.$extension"
./scripts/liquiddroid --no-daemon -I scripts/host-library.gradle \
    :liquid:testDebugUnitTest :compose:testDebugUnitTest \
    :compose-source:glasmio-core:testDebugUnitTest :compose-source:glasmio-glass:testDebugUnitTest \
    :compose-source:glasmio-scaffold:testDebugUnitTest :compose-source:glasmio-ui:testDebugUnitTest "$@"
python3 - <<'PY'
from pathlib import Path
from xml.etree import ElementTree as ET

total = 0
paths = [Path("library/compose"), Path("library/liquid")]
paths.extend(Path("dependencies/compose/glasmio-" + name) for name in ["core", "glass", "scaffold", "ui"])
for module in paths:
    suites = [ET.parse(xml).getroot() for xml in module.glob("build/test-results/testDebugUnitTest/TEST-*.xml")]
    count = sum(int(suite.attrib["tests"]) for suite in suites)
    missed = sum(int(suite.get(k, 0)) for suite in suites for k in ["errors", "failures", "skipped"])
    if not count or missed:
        raise SystemExit(f"{module} reported {count} tests and {missed} missed or failed checks")
    print(module, count)
    total += count
print(f"{total} tests passed with no skips")
PY
