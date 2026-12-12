#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

echo "=== [1/3] Generate eterna_sample_33.cube & salin ke target resource ==="
python3 scripts/generate_eterna_cube.py

echo ""
echo "=== [2/3] Validasi seluruh preset JSON & file .cube ==="
python3 scripts/validate_luts.py

echo ""
echo "=== [3/3] Ringkasan file resource yang siap di-bundle ==="
ls -lh assets/luts/eterna_sample_33.cube 2>/dev/null || true
ls -lh LutCameraIOS/Resources/SampleLuts/eterna_sample_33.cube 2>/dev/null || true
ls -lh LutCameraAndroid/app/src/main/res/raw/eterna_sample_33.cube 2>/dev/null || true
