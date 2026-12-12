import math
from pathlib import Path


def clamp(value: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return max(lo, min(hi, value))


def eterna_curve(x: float) -> float:
    lifted = 0.035 + 0.925 * x
    s_curve = lifted * lifted * (3.0 - 2.0 * lifted)
    blended = 0.72 * lifted + 0.28 * s_curve
    if blended > 0.75:
        t = (blended - 0.75) / 0.25
        blended = 0.75 + 0.21 * (1.0 - math.exp(-1.6 * t)) / (1.0 - math.exp(-1.6))
    return clamp(blended)


def apply_eterna_look(r: float, g: float, b: float) -> tuple[float, float, float]:
    luma = 0.2126 * r + 0.7152 * g + 0.0722 * b
    sat = 0.83
    r = luma + (r - luma) * sat
    g = luma + (g - luma) * sat
    b = luma + (b - luma) * sat

    r = eterna_curve(clamp(r))
    g = eterna_curve(clamp(g))
    b = eterna_curve(clamp(b))

    shadow_weight = (1.0 - luma) ** 2.0
    highlight_weight = luma ** 1.8

    ro = clamp(r - 0.012 * shadow_weight + 0.010 * highlight_weight)
    go = clamp(g + 0.004 * shadow_weight + 0.003 * highlight_weight)
    bo = clamp(b + 0.014 * shadow_weight - 0.008 * highlight_weight)
    return ro, go, bo


def write_cube(target_path: Path, size: int = 33, title: str = "Fujifilm Eterna Sample Look") -> None:
    target_path.parent.mkdir(parents=True, exist_ok=True)
    with target_path.open("w", encoding="utf-8", newline="\n") as f:
        f.write(f'TITLE "{title}"\n')
        f.write(f"LUT_3D_SIZE {size}\n")
        f.write("DOMAIN_MIN 0.0 0.0 0.0\n")
        f.write("DOMAIN_MAX 1.0 1.0 1.0\n\n")

        for bi in range(size):
            b = bi / (size - 1)
            for gi in range(size):
                g = gi / (size - 1)
                for ri in range(size):
                    r = ri / (size - 1)
                    ro, go, bo = apply_eterna_look(r, g, b)
                    f.write(f"{ro:.6f} {go:.6f} {bo:.6f}\n")


def main() -> None:
    repo_root = Path(__file__).resolve().parent.parent
    size = 33
    filename = "eterna_sample_33.cube"

    destinations: list[Path] = [
        repo_root / "assets" / "luts" / filename,
    ]

    ios_dir = repo_root / "LutCameraIOS"
    if ios_dir.is_dir():
        destinations.append(ios_dir / "Resources" / "SampleLuts" / filename)

    android_res_dir = repo_root / "LutCameraAndroid" / "app" / "src" / "main" / "res"
    if android_res_dir.is_dir():
        destinations.append(android_res_dir / "raw" / filename)

    for dest in destinations:
        write_cube(dest, size=size)
        print(f"Wrote: {dest}")


if __name__ == "__main__":
    main()
