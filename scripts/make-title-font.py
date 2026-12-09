#!/usr/bin/env python3
"""
Makes app/src/main/res/font/title_flex.ttf, the display face of the page
titles of the settings, from Google Sans Flex (SIL OFL 1.1, no Reserved Font
Name; licence and trademark notes in app/src/main/assets/licenses/
google-sans-flex/).

The input is the variable font of google/fonts at the commit pinned below,
checked by its SHA-256. The output keeps two axes, weight (600..1000) and
width (100..151); roundness is pinned at its fullest (ROND 100), optical size
at display (opsz 144), slant upright. It holds Basic Latin and Latin-1 (the
letters of English and Italian, among others) and the typographic quotes, dashes and ellipsis; any other
character falls back to the system font. The family is renamed "WFAS Title"
(the Google marks are not used for a modified version, see TRADEMARKS.md);
the copyright and licence names are kept.

The result does not depend on the time it is made: the head table keeps the
upstream dates. With the fontTools version pinned below the output is the
same file, byte for byte, as the SHA-256 printed at the end, which is also
recorded in the header comment of Type.kt.

Usage: scripts/make-title-font.py PATH/TO/GoogleSansFlex[ROND,opsz,slnt,wdth,wght].ttf
(the file is ofl/googlesansflex/ in https://github.com/google/fonts at
FONTS_COMMIT).
"""
import hashlib
import io
import sys

FONTS_COMMIT = "1179807583d55291a13604e30b6affd988d08bb4"
INPUT_SHA256 = "a9ac770798857d5e8ac593ced42b22e40a7c08cec98319f92b0eccc2783a77ba"
FONTTOOLS_VERSION = "4.60.1"
OUTPUT = "app/src/main/res/font/title_flex.ttf"
FAMILY = "WFAS Title"

UNICODES = (
    list(range(0x20, 0x7F))        # Basic Latin
    + list(range(0xA0, 0x100))     # Latin-1 Supplement
    + [0x2013, 0x2014, 0x2018, 0x2019, 0x201C, 0x201D, 0x2026, 0x20AC]
)


def main(argv):
    if len(argv) != 2:
        sys.exit(__doc__)
    import fontTools
    if fontTools.version != FONTTOOLS_VERSION:
        sys.exit("fontTools %s is needed (pip install fonttools==%s), not %s"
                 % (FONTTOOLS_VERSION, FONTTOOLS_VERSION, fontTools.version))
    from fontTools.ttLib import TTFont
    from fontTools.varLib import instancer
    from fontTools import subset

    data = open(argv[1], "rb").read()
    got = hashlib.sha256(data).hexdigest()
    if got != INPUT_SHA256:
        sys.exit("unexpected input: SHA-256 %s, pinned %s" % (got, INPUT_SHA256))

    font = TTFont(io.BytesIO(data), lazy=False)
    created, modified = font["head"].created, font["head"].modified

    # Subset first (it also drops the glyphs no character maps to, such as
    # the logo), then pin the axes.
    options = subset.Options()
    # fontTools' default features (kerning, ligatures, marks): the
    # stylistic sets and alternates are left out.
    options.name_IDs = [0, 1, 2, 3, 4, 5, 6, 13, 14]
    options.notdef_outline = True
    options.drop_tables += ["STAT", "BASE"]
    sub = subset.Subsetter(options)
    sub.populate(unicodes=UNICODES)
    sub.subset(font)
    font = instancer.instantiateVariableFont(
        font,
        {"ROND": 100, "opsz": 144, "slnt": 0, "wght": (600, 1000), "wdth": (100, 151)},
        updateFontNames=False,
    )

    names = font["name"]
    for rec in list(names.names):
        if rec.nameID == 1:
            rec.string = FAMILY
        elif rec.nameID in (3, 4):
            rec.string = FAMILY + " Regular"
        elif rec.nameID == 6:
            rec.string = FAMILY.replace(" ", "") + "-Regular"

    font["head"].created = created
    font["head"].modified = modified
    font.recalcTimestamp = False

    out = io.BytesIO()
    font.save(out)
    data = out.getvalue()
    with open(OUTPUT, "wb") as f:
        f.write(data)
    print("%s  %s (%d bytes)" % (hashlib.sha256(data).hexdigest(), OUTPUT, len(data)))


if __name__ == "__main__":
    main(sys.argv)
