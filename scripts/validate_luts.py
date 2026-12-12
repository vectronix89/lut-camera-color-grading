import json
from pathlib import Path


def validate_cube_file(cube_path: Path) -> None:
    lines = cube_path.read_text(encoding="utf-8").splitlines()
    lut_size = None
    triplets: list[tuple[float, float, float]] = []

    for idx, raw_line in enumerate(lines, start=1):
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("TITLE") or line.startswith("DOMAIN_MIN") or line.startswith("DOMAIN_MAX"):
            continue
        if line.startswith("LUT_3D_SIZE"):
            parts = line.split()
            if len(parts) != 2 or not parts[1].isdigit():
                raise ValueError(f"{cube_path}:{idx} invalid LUT_3D_SIZE")
            lut_size = int(parts[1])
            continue

        parts = line.split()
        if len(parts) != 3:
            raise ValueError(f"{cube_path}:{idx} expected 3 float values, got {len(parts)}")
        r, g, b = float(parts[0]), float(parts[1]), float(parts[2])
        triplets.append((r, g, b))

    if lut_size is None or lut_size <= 1:
        raise ValueError(f"{cube_path} missing valid LUT_3D_SIZE")
    expected = lut_size ** 3
    if len(triplets) != expected:
        raise ValueError(f"{cube_path} expected {expected} RGB rows, got {len(triplets)}")


def validate_preset_json(json_path: Path, repo_root: Path) -> None:
    data = json.loads(json_path.read_text(encoding="utf-8"))
    for req_key in ("id", "name", "lut_size", "default_intensity", "lut_file"):
        if req_key not in data:
            raise ValueError(f"{json_path} missing required key '{req_key}'")
    intensity = float(data["default_intensity"])
    if not (0.0 <= intensity <= 1.0):
        raise ValueError(f"{json_path} default_intensity out of range [0.0, 1.0]: {intensity}")
    lut_file = Path(data["lut_file"])
    candidate = repo_root / "assets" / "luts" / lut_file.name
    if not candidate.exists():
        raise ValueError(f"{json_path} references missing LUT file '{candidate}'")


def main() -> None:
    repo_root = Path(__file__).resolve().parent.parent
    cube_files = sorted(repo_root.rglob("*.cube"))
    if not cube_files:
        raise SystemExit("No .cube files found to validate.")

    for cf in cube_files:
        validate_cube_file(cf)
        print(f"[OK] {cf.relative_to(repo_root)}")

    preset_files = sorted((repo_root / "assets" / "presets").glob("*.preset.json"))
    for pf in preset_files:
        validate_preset_json(pf, repo_root)
        print(f"[OK] {pf.relative_to(repo_root)}")


if __name__ == "__main__":
    main()
