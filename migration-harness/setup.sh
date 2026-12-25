#!/usr/bin/env bash
# Check out the pinned QuantLib and build it with all probes. Safe to run again: only what changed is rebuilt.

set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

echo "=== 1/2 checking out the pinned QuantLib ==="
git submodule update --init --recursive
git submodule status

echo "=== 2/2 building QuantLib and the probes ==="
cmake -S cpp -B cpp/build \
  -DCMAKE_BUILD_TYPE=Release \
  -DQL_BUILD_EXAMPLES=OFF \
  -DQL_BUILD_TEST_SUITE=OFF \
  -DQL_BUILD_BENCHMARK=OFF
# -k: one probe that does not compile must not hide the state of the others. regenerate.py names what is missing.
cmake --build cpp/build --parallel "${JOBS:-$(getconf _NPROCESSORS_ONLN)}" -- -k

echo "Run ./regenerate.py to compare the references, or ./regenerate.py --write to replace them."
