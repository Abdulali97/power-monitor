#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build
umask 077
npm run build --prefix web
./gradlew :core:simClasspath --console=plain
: > build/simulation.log
PM_DEV=1 java -cp "$(cat build/sim-classpath.txt)" power.SimulateKt > build/simulation.log 2>&1 &
runner=$!
trap 'kill "$runner" 2>/dev/null || true' EXIT
for _ in {1..100}; do
  kill -0 "$runner" || { echo 'Simulator failed. Check port 9443 and build/simulation.log.'; exit 1; }
  if grep -q '^Viewer ' build/simulation.log; then break; fi
  sleep .3
done
grep -q '^Viewer ' build/simulation.log
cd web
if [[ ${PM_TOUR:-} == 1 ]]; then node e2e/gallery.mjs; else npm run e2e; fi
