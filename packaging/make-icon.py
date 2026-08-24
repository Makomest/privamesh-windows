"""Build the Windows icon from the iOS app mark.

Kept as a script rather than a committed binary chain: the mark changes, and a
regenerated .ico should be reproducible from the same 1024 px source the phones
ship. Run from the repository root: python3 packaging/make-icon.py
"""

from PIL import Image, ImageFilter

SOURCE = "../PrivaMesh-Release/privamesh/Assets.xcassets/AppIcon.appiconset/icon-1024.png"
OUT = "packaging/PrivaMesh.ico"

# Windows draws icons at each of these. Leaving one out makes it scale a
# neighbour, and a scaled mesh goes soft.
SIZES = [16, 24, 32, 48, 64, 128, 256]


def layer(base: Image.Image, size: int) -> Image.Image:
    """One size of the icon.

    The mark is a mesh of hairlines. Downscaling straight to 16 or 24 px averages
    them into the black background and the icon becomes a smudge, so the lines
    are thickened first, at a scale where they still exist.
    """
    img = base
    if size <= 64:
        steps = 3 if size <= 24 else 2 if size <= 48 else 1
        img = img.resize((256, 256), Image.LANCZOS)
        for _ in range(steps):
            img = img.filter(ImageFilter.MaxFilter(3))
    return img.resize((size, size), Image.LANCZOS)


def main() -> None:
    base = Image.open(SOURCE).convert("RGBA")
    layers = [layer(base, size) for size in SIZES]
    layers[-1].save(
        OUT,
        format="ICO",
        sizes=[(s, s) for s in SIZES],
        append_images=layers[:-1],
    )
    print(f"wrote {OUT}: {', '.join(str(s) for s in SIZES)}")


if __name__ == "__main__":
    main()
