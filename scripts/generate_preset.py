import argparse
import json
import math
import os
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any

FREE_LLM_API_URL = "https://api.freellmapi.com/v1/chat/completions"


def clamp(val: float, lo: float, hi: float) -> float:
    return max(lo, min(hi, float(val)))


def request_preset_from_freellmapi(
    mood: str,
    api_key: str,
    model: str = "gpt-4o-mini",
    lut_size: int = 33,
) -> dict[str, Any]:
    system_prompt = (
        "Kamu adalah colorist teknis untuk aplikasi iOS/Android. "
        "Balas HANYA dengan satu objek JSON valid tanpa markdown fence atau penjelasan.\n"
        "Skema wajib:\n"
        "{\n"
        '  "id": "string-kebab-case",\n'
        '  "name": "Nama Preset Singkat",\n'
        '  "version": 1,\n'
        '  "color_space_input": "rec709_srgb",\n'
        f'  "lut_size": {lut_size},\n'
        '  "default_intensity": 0.85,\n'
        '  "parameters": {\n'
        '    "exposure_ev": 0.0,\n'
        '    "contrast": 0.90,\n'
        '    "saturation": 0.84,\n'
        '    "black_lift": 0.035,\n'
        '    "highlight_rolloff": 0.75,\n'
        '    "shadow_tint_rgb": [-0.012, 0.004, 0.014],\n'
        '    "highlight_tint_rgb": [0.010, 0.003, -0.008]\n'
        "  }\n"
        "}"
    )

    payload = {
        "model": model,
        "temperature": 0.35,
        "messages": [
            {"role": "system", "content": system_prompt},
            {"role": "user", "content": f"Buat color preset untuk mood: {mood}"},
        ],
    }

    req = urllib.request.Request(
        FREE_LLM_API_URL,
        data=json.dumps(payload).encode("utf-8"),
        headers={
            "Content-Type": "application/json",
            "Authorization": f"Bearer {api_key}",
        },
        method="POST",
    )

    with urllib.request.urlopen(req, timeout=30) as resp:
        body = json.loads(resp.read().decode("utf-8"))

    content = body["choices"][0]["message"]["content"].strip()
    if content.startswith("```"):
        lines = [line for line in content.splitlines() if not line.strip().startswith("```")]
        content = "\n".join(lines).strip()

    return json.loads(content)


def validate_and_sanitize_preset(raw: dict[str, Any], default_lut_size: int = 33) -> dict[str, Any]:
    size_candidate = raw.get("lut_size", default_lut_size)
    lut_size = int(size_candidate) if isinstance(size_candidate, (int, float)) else default_lut_size
    if lut_size not in (17, 33, 65):
        lut_size = default_lut_size

    params = raw.get("parameters")
    if not isinstance(params, dict):
        params = {}

    sh_raw = params.get("shadow_tint_rgb", [-0.012, 0.004, 0.014])
    hi_raw = params.get("highlight_tint_rgb", [0.010, 0.003, -0.008])

    sh_tint = (
        [round(clamp(x, -0.15, 0.15), 4) for x in sh_raw]
        if isinstance(sh_raw, list) and len(sh_raw) == 3
        else [-0.012, 0.004, 0.014]
    )
    hi_tint = (
        [round(clamp(x, -0.15, 0.15), 4) for x in hi_raw]
        if isinstance(hi_raw, list) and len(hi_raw) == 3
        else [0.010, 0.003, -0.008]
    )

    raw_id = str(raw.get("id", "eterna-variant")).strip().lower()
    safe_id = "".join(c if c.isalnum() or c in ("-", "_") else "-" for c in raw_id).strip("-_")
    if not safe_id:
        safe_id = "eterna-variant"

    name = str(raw.get("name", "Eterna Variant")).strip()
    if not name:
        name = "Eterna Variant"

    return {
        "id": safe_id,
        "name": name[:60],
        "version": 1,
        "color_space_input": "rec709_srgb",
        "lut_size": lut_size,
        "default_intensity": round(clamp(raw.get("default_intensity", 0.85), 0.0, 1.0), 3),
        "parameters": {
            "exposure_ev": round(clamp(params.get("exposure_ev", 0.0), -1.5, 1.5), 3),
            "contrast": round(clamp(params.get("contrast", 0.90), 0.4, 1.8), 3),
            "saturation": round(clamp(params.get("saturation", 0.84), 0.0, 1.8), 3),
            "black_lift": round(clamp(params.get("black_lift", 0.035), -0.05, 0.15), 4),
            "highlight_rolloff": round(clamp(params.get("highlight_rolloff", 0.75), 0.4, 0.95), 3),
            "shadow_tint_rgb": sh_tint,
            "highlight_tint_rgb": hi_tint,
        },
        "lut_file": f"{safe_id.replace('-', '_')}_{lut_size}.cube",
    }


def transform_rgb(r: float, g: float, b: float, p: dict[str, Any]) -> tuple[float, float, float]:
    gain = 2.0 ** p["exposure_ev"]
    r *= gain
    g *= gain
    b *= gain

    c = p["contrast"]
    r = 0.5 + (r - 0.5) * c
    g = 0.5 + (g - 0.5) * c
    b = 0.5 + (b - 0.5) * c

    luma = 0.2126 * r + 0.7152 * g + 0.0722 * b
    sat = p["saturation"]
    r = luma + (r - luma) * sat
    g = luma + (g - luma) * sat
    b = luma + (b - luma) * sat

    lift = p["black_lift"]
    roll_start = p["highlight_rolloff"]
    graded: list[float] = []
    for ch in (r, g, b):
        val = lift + (1.0 - max(0.0, lift)) * ch
        if val > roll_start and roll_start < 0.999:
            span = 1.0 - roll_start
            t = (val - roll_start) / span
            val = roll_start + span * (1.0 - math.exp(-1.5 * t)) / (1.0 - math.exp(-1.5))
        graded.append(clamp(val, 0.0, 1.0))

    ro, go, bo = graded
    w_sh = clamp((1.0 - luma) ** 2.0, 0.0, 1.0)
    w_hi = clamp(luma ** 1.8, 0.0, 1.0)
    sh = p["shadow_tint_rgb"]
    hi = p["highlight_tint_rgb"]

    return (
        clamp(ro + sh[0] * w_sh + hi[0] * w_hi, 0.0, 1.0),
        clamp(go + sh[1] * w_sh + hi[1] * w_hi, 0.0, 1.0),
        clamp(bo + sh[2] * w_sh + hi[2] * w_hi, 0.0, 1.0),
    )


def write_cube_file(preset: dict[str, Any], target_cube: Path) -> None:
    size = preset["lut_size"]
    p = preset["parameters"]
    target_cube.parent.mkdir(parents=True, exist_ok=True)

    with target_cube.open("w", encoding="utf-8", newline="\n") as f:
        f.write(f'TITLE "{preset["name"]}"\n')
        f.write(f"LUT_3D_SIZE {size}\n")
        f.write("DOMAIN_MIN 0.0 0.0 0.0\n")
        f.write("DOMAIN_MAX 1.0 1.0 1.0\n\n")

        for bi in range(size):
            b = bi / (size - 1)
            for gi in range(size):
                g = gi / (size - 1)
                for ri in range(size):
                    r = ri / (size - 1)
                    ro, go, bo = transform_rgb(r, g, b, p)
                    f.write(f"{ro:.6f} {go:.6f} {bo:.6f}\n")


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate validated LUT preset JSON + .cube via FreeLLMAPI")
    parser.add_argument("--mood", default="Eterna filmic senja dengan shadow sejuk lembut")
    parser.add_argument("--size", type=int, default=33, choices=[17, 33, 65])
    parser.add_argument("--model", default="gpt-4o-mini")
    args = parser.parse_args()

    repo_root = Path(__file__).resolve().parent.parent
    presets_dir = repo_root / "assets" / "presets"
    luts_dir = repo_root / "assets" / "luts"
    presets_dir.mkdir(parents=True, exist_ok=True)
    luts_dir.mkdir(parents=True, exist_ok=True)

    api_key = os.environ.get("FREE_LLM_API_KEY", "").strip()
    if api_key:
        try:
            raw_preset = request_preset_from_freellmapi(args.mood, api_key, args.model, args.size)
        except (urllib.error.URLError, TimeoutError, ValueError, KeyError) as exc:
            print(f"Fallback ke preset lokal: {exc}")
            raw_preset = {"id": "eterna-dusk-fallback", "name": "Eterna Dusk Fallback", "lut_size": args.size}
    else:
        raw_preset = {"id": "eterna-dusk-local", "name": "Eterna Dusk Local", "lut_size": args.size}

    preset = validate_and_sanitize_preset(raw_preset, default_lut_size=args.size)
    json_path = presets_dir / f"{preset['id']}.preset.json"
    json_path.write_text(json.dumps(preset, indent=2) + "\n", encoding="utf-8")

    primary_cube = luts_dir / preset["lut_file"]
    write_cube_file(preset, primary_cube)

    ios_luts = repo_root / "LutCameraIOS" / "Resources" / "SampleLuts"
    if ios_luts.is_dir():
        write_cube_file(preset, ios_luts / preset["lut_file"])

    android_raw = repo_root / "LutCameraAndroid" / "app" / "src" / "main" / "res" / "raw"
    if android_raw.parent.is_dir():
        write_cube_file(preset, android_raw / preset["lut_file"])

    print(f"Saved preset JSON : {json_path}")
    print(f"Saved 3D LUT      : {primary_cube}")


if __name__ == "__main__":
    main()
