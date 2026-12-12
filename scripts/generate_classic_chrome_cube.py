import math
from pathlib import Path


def clamp(value: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return max(lo, min(hi, value))


def classic_chrome_curve(x: float) -> float:
    lifted = 0.022 + 0.945 * x
    s = lifted * lifted * (3.0 - 2.0 * lifted)
    blended = 0.58 * lifted + 0.42 * s
    if blended > 0.72:
        t = (blended - 0.72) / 0.28
        blended = 0.72 + 0.22 * (1.0 - math.exp(-1.8 * t)) / (1.0 - math.exp(-1.8))
    return clamp(blended)


def apply_classic_chrome(r: float, g: float, b: float) -> tuple[float, float, float]:
    luma = 0.2126 * r + 0.7152 * g + 0.0722 * b
    sat = 0.76
    r = luma + (r - luma) * sat
    g = luma + (g - luma) * sat
    b = luma + (b - luma) * sat

    r = classic_chrome_curve(clamp(r))
    g = classic_chrome_curve(clamp(g))
    b = classic_chrome_curve(clamp(b))

    shadow_w = (1.0 - luma) ** 2.0
    highlight_w = luma ** 1.7

    ro = clamp(r + 0.008 * shadow_w + 0.014 * highlight_w)
    go = clamp(g - 0.002 * shadow_w + 0.004 * highlight_w)
    bo = clamp(b + 0.006 * shadow_w - 0.012 * highlight_w)
    return ro, go, bo


def write_cube(target_path: Path, size: int = 33, title: str = "Classic Chrome Editorial Look") -> None:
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
                    ro, go, bo = apply_classic_chrome(r, g, b)
                    f.write(f"{ro:.6f} {go:.6f} {bo:.6f}\n")


def main() -> None:
    repo_root = Path(__file__).resolve().parent.parent
    size = 33
    filename = "classic_chrome_33.cube"

    destinations = [
        repo_root / "assets" / "luts" / filename,
        repo_root / "LutCameraIOS" / "LutCameraIOS" / "Resources" / "SampleLuts" / filename,
        repo_root / "LutCameraAndroid" / "app" / "src" / "main" / "res" / "raw" / filename,
    ]
    for dest in destinations:
        write_cube(dest, size=size)
        print(f"Wrote: {dest}")


if __name__ == "__main__":
    main()
