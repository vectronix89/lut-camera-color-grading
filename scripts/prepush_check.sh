#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

python3 scripts/generate_eterna_cube.py
python3 scripts/validate_luts.py
echo "Pre-push LUT validation passed."
