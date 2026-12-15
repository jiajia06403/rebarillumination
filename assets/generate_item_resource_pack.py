# -*- coding: utf-8 -*-
"""
Generate a TEST resource pack that replaces the inventory icons of Rebar
Illumination lamps with procedurally generated ORTHOGRAPHIC 3D models.

Mechanism (mirrors pylonmc/rebar-pack-generator-template + pylon-resource-pack):
  - Each lamp item has ITEM_MODEL = <color>.stainedGlassMaterial.key, so the
    client resolves the icon through "assets/minecraft/items/<glass>.json".
  - Rebar writes the item key (e.g. "rebarillumination:sphere_lamp") into
    custom_model_data string[0] via ItemStackBuilder.rebar(...).
  - LampVariants.variantize additionally writes string[1] = "lamp_core=present"
    or "lamp_core=empty" (whether the lamp has a wick at all; the wick *type*
    is ignored). Rainbow lamps also get string[2] = "lamp_color=rainbow",
    because rainbow shares WHITE_STAINED_GLASS with the white lamp.
  - We override each backing glass item definition with nested
    "minecraft:select"s on custom_model_data:
        index 0: shape item key ->
          index 2 (white glass only): "lamp_color=rainbow" -> rainbow branch,
            fallback -> white branch
          index 1: "core"/"empty" -> one of two models:
            with core: wick cuboid inside a translucent shell cuboid
            empty:     translucent hollow shell cuboid only (no wick)
  - fallback points back to the vanilla glass model, so players WITHOUT the
    pack see the original stained glass (graceful degradation). Fallbacks use
    each vanilla item's real model path: block items resolve to
    "minecraft:block/<id>", plain items to "minecraft:item/<id>".
  - Rebar guide navigation icons are vanilla items carrying the same
    custom_model_data tags (shape key + core state), so we also override those
    vanilla items (scoped by custom_model_data) to show the lamp model. Their
    fallback stays the vanilla item: without the pack each shape keeps a
    distinct vanilla icon (see GUIDE_ICON_ITEMS).

Material -> model:
  - The two layers are still the core idea, now as real 3D geometry:
      shell: translucent colored glass face (rim + vanilla-style glints;
             colorless keeps only rim + glints, body fully transparent)
      wick : warm glowing core face (hot white centre -> amber rim)
  - Both are 16x16 full-face textures shared by every shape/color (one wick
    face + one shell face per color/state), stored under textures/block and
    registered in the block atlas, because block/block models resolve their
    textures from the block atlas (item atlas alone leaves them missing).
  - Geometry comes from the in-game block scales (see SHAPE_SIZES): each shape
    is a centered cuboid pair in 0..16 block-model space. Models use
    parent "minecraft:block/block", so the inventory renders them in the
    vanilla orthographic isometric projection (no perspective).
  - Icon-16x16.png is only used for pack.png (the pack's list icon).
  - Animated textures (vertical frame strips + .png.mcmeta, matching the real
    in-game behavior instead of a static rainbow gradient):
      * shell_face_rainbow(.empty): 16 frames, one per stained-glass color in
        RainbowLamp.RAINBOW_COLORS order (white first), frametime 10 ticks
        (= default rainbow-color-change-interval), no interpolation because
        the placed lamp hard-switches color each interval.
      * illumar_rainbow: 32 frames of the diagonal rainbow hue sweep flowing
        across the pile, frametime 2 ticks with interpolation (smooth shimmer;
        frame 0 equals the old static icon).
  - Illumar (荧光粉) item icons use the vanilla glowstone_dust.png sprite
    (assets/glowstone_dust.png) as their base, keeping its pile silhouette and
    granular shading, recoloured per dye by mapping its 7 dust tones onto a
    tinted ramp. In the spirit of Project Red: Illumination, a two-pixel light
    pastel outline is added around the pile (outer ring lighter, inner ring
    slightly deeper); rainbow sweeps hue diagonally. They are wired through
    the base dye item definitions, scoped by custom_model_data[0] = the Rebar
    item key (rebarillumination:illumar_*), so vanilla dyes fall back to their
    vanilla model untouched.

Outputs (all under ./build/, an ignored runtime cache folder):
  - build/item_pack_build/           unpacked pack, kept for inspection
  - build/RebarIlluminationIcons.zip installable resource pack
  - build/item_pack_preview.png      orthographic software render contact sheet

Run:   python assets/generate_item_resource_pack.py
Deps:  Pillow
"""
import os
import json
import math
import colorsys
import shutil
import zipfile
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
# Every generated artifact goes into one ignored cache folder (assets/.gitignore),
# so the source tree stays clean no matter how many times the script runs.
OUT = os.path.join(HERE, "build")
BUILD = os.path.join(OUT, "item_pack_build")
ZIP_PATH = os.path.join(OUT, "RebarIlluminationIcons.zip")
PREVIEW_PATH = os.path.join(OUT, "item_pack_preview.png")
ICON_PATH = os.path.join(HERE, "icon-16x16.png")  # pack.png (project mark)

NAMESPACE = "rebarillumination"
PACK_NAME = "Rebar Illumination Icons"

# shape -> item key suffix (matches LampKeys.mergedLampKey: blockKeyPrefix)
# order: lamp, pillar_lamp, bar_lamp, sphere_lamp, patch_lamp
SHAPES = [
    "lamp",
    "pillar_lamp",
    "bar_lamp",
    "sphere_lamp",
    "patch_lamp",
]

# shape -> (shell xyz scale, wick xyz scale), centered at (8, 8, 8) in the
# 16x16x16 block-model space. Scales mirror TransformBuilder.scale(...) in the
# block classes (LampBlock / PillarLampBlock / BarLampBlock / SphereLampBlock /
# PatchLampBlock). The wick is slightly inset so it sits inside the shell
# without z-fighting.
SHAPE_SIZES = {
    "lamp":        ((1.000, 1.000, 1.000), (0.750, 0.750, 0.750)),
    "pillar_lamp": ((0.301, 0.801, 0.301), (0.200, 0.600, 0.200)),
    "bar_lamp":    ((0.201, 0.801, 0.201), (0.120, 0.600, 0.120)),
    "sphere_lamp": ((0.501, 0.501, 0.501), (0.300, 0.300, 0.300)),
    "patch_lamp":  ((0.501, 0.501, 0.151), (0.300, 0.300, 0.100)),
}

# color -> (approximate dye RGB, backing vanilla ITEM_MODEL key)
# RAINBOW shares WHITE_STAINED_GLASS with WHITE; they are told apart by the
# extra custom_model_data tag (index 2, "lamp_color=rainbow"). Its rgb is None
# because its icon is an animated strip cycling the 16 stained-glass colors
# like the placed lamp (see RAINBOW_ANIM_COLORS).
COLORS = [
    ("white",      (252, 252, 246), "minecraft:white_stained_glass"),
    ("rainbow",    None,            "minecraft:white_stained_glass"),
    ("orange",     (249, 128, 29),  "minecraft:orange_stained_glass"),
    ("magenta",    (199, 78, 189),  "minecraft:magenta_stained_glass"),
    ("light_blue", (58, 179, 218),  "minecraft:light_blue_stained_glass"),
    ("yellow",     (254, 216, 61),  "minecraft:yellow_stained_glass"),
    ("lime",       (128, 199, 31),  "minecraft:lime_stained_glass"),
    ("pink",       (243, 139, 170), "minecraft:pink_stained_glass"),
    ("gray",       (71, 79, 82),    "minecraft:gray_stained_glass"),
    ("light_gray", (157, 157, 157), "minecraft:light_gray_stained_glass"),
    ("cyan",       (22, 156, 156),  "minecraft:cyan_stained_glass"),
    ("purple",     (137, 50, 184),  "minecraft:purple_stained_glass"),
    ("blue",       (60, 68, 170),   "minecraft:blue_stained_glass"),
    ("brown",      (131, 84, 50),   "minecraft:brown_stained_glass"),
    ("green",      (94, 124, 22),   "minecraft:green_stained_glass"),
    ("red",        (176, 46, 38),   "minecraft:red_stained_glass"),
    ("black",      (29, 29, 33),    "minecraft:black_stained_glass"),
    ("colorless",  (170, 205, 222), "minecraft:glass"),
]

# Vanilla stained-glass body colours (average RGB of each 1.21.x stained glass
# block texture). Shell faces use these instead of the dye RGB so the glass
# looks like the real stained glass block in the inventory. "colorless" is
# drawn from the vanilla glass.png pattern (VANILLA_GLASS_MAP) instead.
GLASS_RGB = {
    "white":      (255, 255, 255),
    "orange":     (216, 127, 51),
    "magenta":    (178, 76, 216),
    "light_blue": (102, 153, 216),
    "yellow":     (229, 229, 51),
    "lime":       (127, 204, 25),
    "pink":       (242, 127, 165),
    "gray":       (76, 76, 76),
    "light_gray": (153, 153, 153),
    "cyan":       (76, 127, 153),
    "purple":     (127, 63, 178),
    "blue":       (51, 76, 178),
    "brown":      (102, 76, 51),
    "green":      (102, 127, 51),
    "red":        (153, 51, 51),
    "black":      (25, 25, 25),
}

# Vanilla glass.png layout: beveled opaque border + two diagonal glints, fully
# transparent interior. A/B/C/D index VANILLA_GLASS_COLORS below.
VANILLA_GLASS_COLORS = {
    "A": (208, 234, 233),
    "B": (168, 208, 217),
    "C": (123, 174, 183),
    "D": (139, 193, 205),
}
VANILLA_GLASS_MAP = [
    "AAAAAAAAAAAAAAAB",
    "A..............B",
    "A...A..........C",
    "A..A...........C",
    "A.B............C",
    "A..............D",
    "A..............C",
    "A..............D",
    "A..............D",
    "A..............D",
    "A..............D",
    "A..............D",
    "B............A.D",
    "A...........A..D",
    "B..............B",
    "BBDBDDDDDDDDDDBB",
]

# custom_model_data tags — must match LampVariants.kt constants.
CORE_TAG_PRESENT = "lamp_core=present"    # string[1]
CORE_TAG_EMPTY = "lamp_core=empty"        # string[1]
COLOR_TAG_RAINBOW = "lamp_color=rainbow"  # string[2], rainbow only

# Rebar guide page buttons: shape -> vanilla fallback item (must match
# RebarIlluminationGuide.shapeFallbackIcon). The guide button stack carries the
# shape key in custom_model_data[0] + the core tag in [1], so overriding these
# vanilla items only affects our guide icons; real vanilla items fall through
# to their vanilla model. Distinct per shape so no-pack players can tell them
# apart.
GUIDE_ICON_ITEMS = {
    "lamp": "minecraft:sea_lantern",
    "pillar_lamp": "minecraft:end_rod",
    "bar_lamp": "minecraft:blaze_rod",
    "sphere_lamp": "minecraft:lantern",
    "patch_lamp": "minecraft:torch",
}
# vanilla fallback model paths (MC 1.21.4+ item definitions: block-backed
# items point at block/<id>, plain items at item/<id>; "minecraft:item/<id>"
# does NOT exist for block items and renders as the purple-black missing model)
GUIDE_FALLBACK_MODELS = {
    "lamp": "minecraft:block/sea_lantern",
    "pillar_lamp": "minecraft:block/end_rod",
    "bar_lamp": "minecraft:item/blaze_rod",
    "sphere_lamp": "minecraft:item/lantern",
    "patch_lamp": "minecraft:item/torch",
}
# addon root guide entry uses the block-lamp icon with a glowstone fallback
ROOT_GUIDE_ICON_ITEM = "minecraft:glowstone"
ROOT_GUIDE_ICON_SHAPE = "lamp"
ROOT_GUIDE_ICON_MODEL = "minecraft:block/glowstone"

# illumar (荧光粉) items: color -> backing vanilla dye item (mirrors
# LampColor.dyeMaterial; COLORLESS has no illumar). White and rainbow share
# white_dye, told apart by custom_model_data[0] = the Rebar item key.
ILLUMAR_COLORS = [
    ("white",      "minecraft:white_dye"),
    ("rainbow",    "minecraft:white_dye"),
    ("orange",     "minecraft:orange_dye"),
    ("magenta",    "minecraft:magenta_dye"),
    ("light_blue", "minecraft:light_blue_dye"),
    ("yellow",     "minecraft:yellow_dye"),
    ("lime",       "minecraft:lime_dye"),
    ("pink",       "minecraft:pink_dye"),
    ("gray",       "minecraft:gray_dye"),
    ("light_gray", "minecraft:light_gray_dye"),
    ("cyan",       "minecraft:cyan_dye"),
    ("purple",     "minecraft:purple_dye"),
    ("blue",       "minecraft:blue_dye"),
    ("brown",      "minecraft:brown_dye"),
    ("green",      "minecraft:green_dye"),
    ("red",        "minecraft:red_dye"),
    ("black",      "minecraft:black_dye"),
]

# In-game rainbow cycle order (RainbowLamp.RAINBOW_COLORS, lower-case names
# matching COLORS / GLASS_RGB keys). The rainbow lamp icon plays one frame per
# color so it matches the placed lamp's hard color switch.
RAINBOW_ANIM_COLORS = [
    "white", "light_gray", "gray", "black", "brown", "red", "orange",
    "yellow", "lime", "green", "cyan", "light_blue", "blue", "purple",
    "magenta", "pink",
]
# Default LampConfig.rainbowColorChangeInterval (ticks per color, 0.5 s).
RAINBOW_LAMP_FRAMETIME = 10
# Rainbow Illumar: flowing hue sweep frames + ticks per frame (interpolated).
ILLUMAR_RAINBOW_FRAMES = 32
ILLUMAR_RAINBOW_FRAMETIME = 2

# Vanilla glass glint pixels on a full 16x16 face: two diagonal streaks near
# the top-left and bottom-right corners (from vanilla glass.png)
FACE_GLINTS = {(4, 2), (3, 3), (2, 4), (13, 12), (12, 13)}

# Vanilla stained-glass alpha levels (body / glint / border). Using the exact
# values keeps our shell the same brightness and transparency as vanilla glass
# instead of looking muddy where the cube's back faces show through.
GLASS_ALPHA_BODY = 102
GLASS_ALPHA_GLINT = 155
GLASS_ALPHA_EDGE = 163

# wick colour ramp: (t, RGB) with t = 1 at the hot centre, 0 at the rim
WICK_RAMP = [
    (0.00, (196, 92, 38)),
    (0.18, (232, 128, 48)),
    (0.38, (252, 170, 72)),
    (0.60, (255, 214, 126)),
    (0.80, (255, 240, 196)),
    (1.00, (255, 254, 244)),
]


# ---------------------------------------------------------------------------
# Procedural material textures (full 16x16 faces shared by all shapes)
# ---------------------------------------------------------------------------
def _ramp_color(t, ramp):
    for i in range(len(ramp) - 1):
        t0, c0 = ramp[i]
        t1, c1 = ramp[i + 1]
        if t <= t1:
            f = 0.0 if t1 == t0 else (t - t0) / (t1 - t0)
            return tuple(int(round(c0[k] + (c1[k] - c0[k]) * f)) for k in range(3))
    return ramp[-1][1]


def stack_frames(frames):
    """Stack square RGBA frames vertically into one animated-texture strip."""
    w, h = frames[0].size
    strip = Image.new("RGBA", (w, h * len(frames)), (0, 0, 0, 0))
    for i, frame in enumerate(frames):
        strip.paste(frame, (0, i * h))
    return strip


# illumar (荧光粉) icons.
# Base: the vanilla modern glowstone-dust sprite (assets/glowstone_dust.png,
# 1.21.x client texture), so the pile silhouette and granular shading are kept
# pixel-for-pixel. We map its 7 warm dust tones onto a dye-tinted ramp, giving
# each colour the same powder pile in that colour.
# Outline: follows Project Red: Illumination's illumar convention — a two-pixel
# light pastel rim outside the pile silhouette (outer ring lighter, inner ring
# slightly deeper), drawn procedurally from the dye colour.
DUST_SRC = os.path.join(HERE, "glowstone_dust.png")
# the seven tones of the vanilla glowstone dust texture, dark -> bright
VANILLA_DUST_TONES = [
    (90, 57, 28),
    (126, 72, 33),
    (142, 86, 46),
    (180, 113, 64),
    (235, 170, 78),
    (255, 188, 94),
    (249, 212, 156),
]
# value / saturation profile of the dust tones (dark shadow -> pale glint)
ILLUMAR_TONES = [
    (0.35, 1.00),
    (0.49, 1.06),
    (0.56, 0.98),
    (0.71, 0.94),
    (0.92, 0.98),
    (1.00, 0.92),
    (0.97, 0.48),
]


_DUST_TONES = None


def _load_dust_tone_map():
    """Read the vanilla dust sprite into {(x, y): tone 0..6}."""
    global _DUST_TONES
    if _DUST_TONES is not None:
        return _DUST_TONES
    src = Image.open(DUST_SRC).convert("RGBA")
    px = src.load()
    tones = {}
    for y in range(src.height):
        for x in range(src.width):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            best, best_d = 0, None
            for i, (tr, tg, tb) in enumerate(VANILLA_DUST_TONES):
                d = (r - tr) ** 2 + (g - tg) ** 2 + (b - tb) ** 2
                if best_d is None or d < best_d:
                    best, best_d = i, d
            tones[(x, y)] = best
    _DUST_TONES = tones
    return tones


def _illumar_palette(hue, saturation):
    """Seven body tones for a dust colour given its HSV hue/saturation."""
    pal = []
    for value, sat_factor in ILLUMAR_TONES:
        sat = max(0.0, min(1.0, saturation * sat_factor))
        r, g, b = colorsys.hsv_to_rgb(hue, sat, value)
        pal.append((int(r * 255), int(g * 255), int(b * 255), 255))
    return pal


def _dilate(mask):
    """8-neighbour dilation of a pixel set."""
    out = set(mask)
    for (x, y) in mask:
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                out.add((x + dx, y + dy))
    return out


def _ring_color(rgb, amount, near_white_scale):
    """Pastel outline tone: dye colour mixed toward white.

    Very light dyes (white / near-white) would mix to almost the same tone for
    both rings, so for them the ring is scaled down slightly to keep the two
    ProjectRed-style outline steps visible.
    """
    r, g, b = rgb
    mix = (
        r + (255 - r) * amount,
        g + (255 - g) * amount,
        b + (255 - b) * amount,
    )
    lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
    scale = near_white_scale if lum > 0.88 else 1.0
    return (
        int(round(mix[0] * scale)),
        int(round(mix[1] * scale)),
        int(round(mix[2] * scale)),
        255,
    )


def draw_illumar(rgb, cname, phase=0.0):
    """Vanilla glowstone-dust pile, dye-tinted, with a ProjectRed-style rim.

    phase shifts the diagonal rainbow hue sweep (0..1) per animation frame.
    """
    tones = _load_dust_tone_map()
    body = set(tones)
    ring_inner = _dilate(body) - body
    ring_outer = _dilate(_dilate(body)) - body - ring_inner

    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()

    if cname == "rainbow":
        hue_for = lambda x, y: ((x + y) / 30.0 + phase) % 1.0
        body_rgb = None
    else:
        r, g, b = [c / 255.0 for c in rgb]
        hue, sat, _value = colorsys.rgb_to_hsv(r, g, b)
        # keep the dye colour rich; neutral dyes stay near-neutral
        sat = min(1.0, sat)
        pal = _illumar_palette(hue, sat)
        hue_for = None

    for (x, y), idx in tones.items():
        if cname == "rainbow":
            px[x, y] = _illumar_palette(hue_for(x, y), 0.72)[idx]
        else:
            px[x, y] = pal[idx]

    for (x, y) in ring_inner:
        if not (0 <= x < 16 and 0 <= y < 16):
            continue
        if cname == "rainbow":
            r, g, b = colorsys.hsv_to_rgb(hue_for(x, y), 0.45, 1.0)
            col = (int(r * 255), int(g * 255), int(b * 255), 255)
        else:
            col = _ring_color(rgb, 0.40, 0.82)
        px[x, y] = col

    for (x, y) in ring_outer:
        if not (0 <= x < 16 and 0 <= y < 16):
            continue
        if cname == "rainbow":
            r, g, b = colorsys.hsv_to_rgb(hue_for(x, y), 0.28, 1.0)
            col = (int(r * 255), int(g * 255), int(b * 255), 255)
        else:
            col = _ring_color(rgb, 0.60, 0.95)
        px[x, y] = col

    return img


def draw_wick_face():
    """Wick face material: hot white centre fading to amber at the corners."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    raw = {}
    for y in range(16):
        for x in range(16):
            u = (x - 7.5) / 7.5
            v = (y - 7.5) / 7.5
            raw[(x, y)] = (u * u + v * v) ** 0.5
    rmax = max(raw.values()) or 1.0
    for (x, y), r in raw.items():
        t = 1.0 - r / rmax
        px[x, y] = _ramp_color(t, WICK_RAMP) + (255,)
    return img


def _is_face_edge(x, y):
    return x == 0 or x == 15 or y == 0 or y == 15


def draw_shell_face(glass_rgb, cname, has_core=True):
    """Shell face material: mirrors the vanilla stained glass texture.

    Coloured glass: uniform stained-glass RGB with vanilla's three alpha
    levels (translucent body 102, diagonal glints 155, 1-px rim 163), so the
    cube's transparent faces read the same as a vanilla stained glass block.
    Colorless glass: vanilla glass.png layout itself — transparent interior,
    beveled opaque border and the two diagonal glints.

    has_core no longer darkens the material (dimming made the empty shell look
    blackened); with/without a wick is told apart by the glowing wick geometry
    that sits inside the shell for the "core" variant.
    """
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    if cname == "colorless":
        for y, row in enumerate(VANILLA_GLASS_MAP):
            for x, ch in enumerate(row):
                if ch == ".":
                    continue
                px[x, y] = VANILLA_GLASS_COLORS[ch] + (255,)
        return img

    for y in range(16):
        for x in range(16):
            if _is_face_edge(x, y):
                alpha = GLASS_ALPHA_EDGE
            elif (x, y) in FACE_GLINTS:
                alpha = GLASS_ALPHA_GLINT
            else:
                alpha = GLASS_ALPHA_BODY
            r, g, b = glass_rgb
            px[x, y] = (r, g, b, alpha)
    return img


def draw_shell_frames(cname, glass_rgb):
    """Frames for a shell material.

    Rainbow is animated: one frame per stained-glass color, in the same order
    the placed RainbowLamp cycles through (RainbowLamp.RAINBOW_COLORS), so the
    inventory icon hard-switches colors just like the real lamp. Others are a
    single static frame.
    """
    if cname == "rainbow":
        return [draw_shell_face(GLASS_RGB[c], c) for c in RAINBOW_ANIM_COLORS]
    return [draw_shell_face(glass_rgb, cname)]


# ---------------------------------------------------------------------------
# Orthographic model JSON builders
# ---------------------------------------------------------------------------
CUBE_FACES = ("down", "up", "north", "south", "west", "east")


def scaled_box(scale, center=(8.0, 8.0, 8.0)):
    half = [s * 8.0 for s in scale]
    frm = [round(c - h, 3) for c, h in zip(center, half)]
    to = [round(c + h, 3) for c, h in zip(center, half)]
    return frm, to


def box_element(box, tex_key):
    frm, to = box
    return {
        "from": frm,
        "to": to,
        "faces": {
            face: {"texture": tex_key, "uv": [0, 0, 16, 16]}
            for face in CUBE_FACES
        },
    }


def ortho_model_json(shape, shell_tex, wick_tex=None):
    """A centered cuboid pair rendered with the vanilla orthographic GUI view.

    The wick element is listed first so it lays down depth before the
    translucent shell blends over it.
    """
    shell_scale, wick_scale = SHAPE_SIZES[shape]
    textures = {"particle": shell_tex, "shell": shell_tex}
    elements = []
    if wick_tex is not None:
        textures["wick"] = wick_tex
        elements.append(box_element(scaled_box(wick_scale), "#wick"))
    elements.append(box_element(scaled_box(shell_scale), "#shell"))
    return {
        "parent": "minecraft:block/block",
        "textures": textures,
        "elements": elements,
    }


def core_choice(shape, cname):
    """Inner select on custom_model_data strings[1]: with wick vs empty shell."""
    base = "{}:item/{}_{}".format(NAMESPACE, shape, cname)
    return {
        "type": "minecraft:select",
        "property": "custom_model_data",
        "index": 1,
        "cases": [
            {
                "when": CORE_TAG_PRESENT,
                "model": {"type": "minecraft:model", "model": base + "_core"},
            },
            {
                "when": CORE_TAG_EMPTY,
                "model": {"type": "minecraft:model", "model": base + "_empty"},
            },
        ],
        # missing tag (older items) -> behave like the classic glowing lamp
        "fallback": {"type": "minecraft:model", "model": base + "_core"},
    }


def color_choice(shape, cnames):
    """Color select for a backing vanilla ITEM_MODEL shared by several colors.

    Only white_stained_glass is shared (white + rainbow): the first color is the
    fallback, extra colors must carry a dedicated tag in COLOR_TAGS.
    """
    primary = cnames[0]
    if len(cnames) == 1:
        return core_choice(shape, primary)
    tags = {"rainbow": COLOR_TAG_RAINBOW}
    cases = []
    for cname in cnames[1:]:
        cases.append({
            "when": tags[cname],
            "model": core_choice(shape, cname),
        })
    return {
        "type": "minecraft:select",
        "property": "custom_model_data",
        "index": 2,
        "cases": cases,
        "fallback": core_choice(shape, primary),
    }


def item_definition(cases, fallback_model):
    return {
        "model": {
            "type": "minecraft:select",
            "property": "custom_model_data",
            "index": 0,
            "cases": cases,
            "fallback": {
                "type": "minecraft:model",
                "model": fallback_model,
            },
        }
    }


def write_json(rel_path, data):
    path = os.path.join(BUILD, rel_path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, separators=(",", ":"))


def write_png(rel_path, img):
    path = os.path.join(BUILD, rel_path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, optimize=True)


def write_mcmeta(png_rel_path, frametime, interpolate=False):
    """Attach an .mcmeta animation to a vertical frame strip PNG."""
    animation = {"frametime": frametime}
    if interpolate:
        animation["interpolate"] = True
    write_json(png_rel_path + ".mcmeta", {"animation": animation})


# ---------------------------------------------------------------------------
# Preview: software-render the 3D models in orthographic isometric projection
# ---------------------------------------------------------------------------
FACE_SHADE = {
    "up": 1.0, "down": 0.5,
    "north": 0.8, "south": 0.8,
    "west": 0.66, "east": 0.66,
}


def box_face_quads(box):
    (x0, y0, z0), (x1, y1, z1) = box
    return {
        "north": [(x0, y1, z0), (x1, y1, z0), (x1, y0, z0), (x0, y0, z0)],
        "south": [(x1, y1, z1), (x0, y1, z1), (x0, y0, z1), (x1, y0, z1)],
        "west":  [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)],
        "east":  [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)],
        "up":    [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
        "down":  [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)],
    }


def _project(p, scale, cx, cy):
    """Orthographic isometric projection (pitch 30 deg, yaw 45 deg)."""
    x, y, z = p[0] - 8.0, p[1] - 8.0, p[2] - 8.0
    u = (x - z) * 0.70710678
    v = (x + z) * 0.35355339 - y * 0.86602540
    return cx + u * scale, cy + v * scale


def render_ortho(shape, shell_img, wick_img=None, size=64, ss=2):
    """Render a shape's two-layer model onto an opaque dark background."""
    canvas_px = size * ss
    bg = (32, 32, 36)
    buf = [[bg[0], bg[1], bg[2]] for _ in range(canvas_px * canvas_px)]

    # fit a full 16-unit cube (~25.2 projected units tall) into the cell
    scale = (canvas_px * 0.82) / 25.17
    cx = cy = canvas_px / 2.0

    shell_scale, wick_scale = SHAPE_SIZES[shape]
    layers = []
    if wick_img is not None:
        layers.append((wick_img, scaled_box(wick_scale)))
    layers.append((shell_img, scaled_box(shell_scale)))

    quads = []
    for img, box in layers:
        for face, corners in box_face_quads(box).items():
            pts = [_project(c, scale, cx, cy) for c in corners]
            depth = sum(c[0] + c[1] + c[2] - 24.0 for c in corners) / 4.0
            quads.append((depth, face, pts, img))
    quads.sort(key=lambda q: q[0])  # far -> near (painter's algorithm)

    for _depth, face, pts, img in quads:
        shade = FACE_SHADE[face]
        p0, p1, _p2, p3 = pts
        e1x, e1y = p1[0] - p0[0], p1[1] - p0[1]
        e3x, e3y = p3[0] - p0[0], p3[1] - p0[1]
        det = e1x * e3y - e3x * e1y
        if abs(det) < 1e-6:
            continue
        minx = max(0, int(min(p[0] for p in pts)))
        maxx = min(canvas_px - 1, int(max(p[0] for p in pts)) + 1)
        miny = max(0, int(min(p[1] for p in pts)))
        maxy = min(canvas_px - 1, int(max(p[1] for p in pts)) + 1)
        tp = img.load()
        for py in range(miny, maxy + 1):
            for pxx in range(minx, maxx + 1):
                dx = pxx + 0.5 - p0[0]
                dy = py + 0.5 - p0[1]
                s = (dx * e3y - dy * e3x) / det
                t = (e1x * dy - e1y * dx) / det
                if s < 0.0 or s > 1.0 or t < 0.0 or t > 1.0:
                    continue
                r, g, b, a = tp[min(15, int(s * 16)), min(15, int(t * 16))]
                if a == 0:
                    continue
                af = a / 255.0
                i = py * canvas_px + pxx
                dst = buf[i]
                dst[0] = dst[0] * (1.0 - af) + r * shade * af
                dst[1] = dst[1] * (1.0 - af) + g * shade * af
                dst[2] = dst[2] * (1.0 - af) + b * shade * af

    out = Image.new("RGB", (canvas_px, canvas_px))
    op = out.load()
    for py in range(canvas_px):
        for pxx in range(canvas_px):
            c = buf[py * canvas_px + pxx]
            op[pxx, py] = (min(255, int(c[0])), min(255, int(c[1])),
                           min(255, int(c[2])))
    if ss > 1:
        out = out.resize((size, size), Image.LANCZOS)
    return out


def build_preview(shell_images, empty_images, wick_img, illumar_images,
                  rainbow_lamp_frames=(), rainbow_illumar_frames=()):
    cell = 64
    gap = 5
    label_w = 100
    header_h = 48
    group_gap = 14
    states_per_shape = 2
    cols = len(SHAPES) * states_per_shape
    footer_h = 96

    width = label_w + cols * (cell + gap) + len(SHAPES) * group_gap + gap
    height = header_h + len(COLORS) * (cell + gap) + gap + footer_h
    sheet = Image.new("RGB", (width, height), (24, 24, 28))
    d = ImageDraw.Draw(sheet)
    font = ImageFont.load_default()

    d.text((label_w, 8),
           "Orthographic 3D models   Left: with wick (shell + core)   "
           "Right: empty shell",
           fill=(230, 200, 120), font=font)
    d.text((label_w, 26),
           "Columns: block / pillar / bar / sphere / patch pairs   "
           "Rows: colors   (rainbow shown at frame 0 = white)",
           fill=(160, 160, 168), font=font)

    def x_of(si, state):
        return (label_w + (si * states_per_shape + state) * (cell + gap)
                + si * group_gap)

    for ci, (cname, _rgb, _key) in enumerate(COLORS):
        y = header_h + ci * (cell + gap)
        d.text((6, y + cell // 2 - 4), cname, fill=(220, 220, 224), font=font)
        for si, shape in enumerate(SHAPES):
            filled = render_ortho(shape, shell_images[cname], wick_img, cell)
            sheet.paste(filled, (x_of(si, 0), y))
            empty = render_ortho(shape, empty_images[cname], None, cell)
            sheet.paste(empty, (x_of(si, 1), y))

    # footer: illumar item icons (vanilla glowstone-dust base, dye-tinted + outline)
    fy = header_h + len(COLORS) * (cell + gap) + gap
    d.text((6, fy), "Illumar (vanilla glowstone dust base, tinted + ProjectRed-style outline)",
           fill=(230, 200, 120), font=font)
    icon_sz = 32
    for i, (cname, _dye) in enumerate(ILLUMAR_COLORS):
        icon = illumar_images[cname]
        bg = Image.new("RGBA", (icon_sz, icon_sz), (32, 32, 36, 255))
        big = icon.resize((icon_sz, icon_sz), Image.NEAREST)
        merged = Image.alpha_composite(bg, big).convert("RGB")
        sheet.paste(merged, (6 + i * (icon_sz + 6), fy + 18))

    # animated rainbow textures: frame swatches (full strips live in the pack)
    ay = fy + 58
    d.text((6, ay),
           "Rainbow animation frames   lamp shell: 16 colors x {} ticks (hard switch)   "
           "illumar: {} frames x {} ticks (interpolated)".format(
               RAINBOW_LAMP_FRAMETIME, ILLUMAR_RAINBOW_FRAMES,
               ILLUMAR_RAINBOW_FRAMETIME),
           fill=(230, 200, 120), font=font)
    sw = 16
    sx = 6
    for frame in rainbow_lamp_frames:
        bg = Image.new("RGBA", (sw, sw), (32, 32, 36, 255))
        cell_img = Image.alpha_composite(
            bg, frame.resize((sw, sw), Image.NEAREST)).convert("RGB")
        sheet.paste(cell_img, (sx, ay + 14))
        sx += sw + 2
    sx += 12
    for frame in rainbow_illumar_frames[::8]:
        bg = Image.new("RGBA", (sw, sw), (32, 32, 36, 255))
        cell_img = Image.alpha_composite(
            bg, frame.resize((sw, sw), Image.NEAREST)).convert("RGB")
        sheet.paste(cell_img, (sx, ay + 14))
        sx += sw + 2

    sheet.save(PREVIEW_PATH)
    return PREVIEW_PATH


# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------
def main():
    os.makedirs(OUT, exist_ok=True)
    if os.path.exists(BUILD):
        shutil.rmtree(BUILD)
    os.makedirs(BUILD)

    # Our lamp models use parent "minecraft:block/block", so the game resolves
    # their textures from the BLOCK atlas. Registering them in the item atlas
    # only would leave every 3D lamp icon as a missing-texture cube.
    block_atlas_sources = []
    item_atlas_sources = []

    # 1) material textures: one shared wick face + shell faces per color/state
    wick_img = draw_wick_face()
    wick_res = "{}:block/wick_face".format(NAMESPACE)
    write_png("assets/{}/textures/block/wick_face.png".format(NAMESPACE),
              wick_img)
    block_atlas_sources.append({"type": "single", "resource": wick_res})

    shell_images = {}
    empty_images = {}
    rainbow_lamp_frames = []
    for cname, _rgb, _key in COLORS:
        shell_rgb = GLASS_RGB.get(cname)
        shell_frames = draw_shell_frames(cname, shell_rgb)
        if cname == "rainbow":
            rainbow_lamp_frames = shell_frames
        shell_images[cname] = shell_frames[0]
        shell_res = "{}:block/shell_face_{}".format(NAMESPACE, cname)
        shell_rel = "assets/{}/textures/block/shell_face_{}.png".format(
            NAMESPACE, cname)
        write_png(shell_rel, stack_frames(shell_frames))
        if len(shell_frames) > 1:
            write_mcmeta(shell_rel, RAINBOW_LAMP_FRAMETIME)
        block_atlas_sources.append({"type": "single", "resource": shell_res})

        empty_frames = draw_shell_frames(cname, shell_rgb)
        empty_images[cname] = empty_frames[0]
        empty_res = "{}:block/shell_face_{}_empty".format(NAMESPACE, cname)
        empty_rel = "assets/{}/textures/block/shell_face_{}_empty.png".format(
            NAMESPACE, cname)
        write_png(empty_rel, stack_frames(empty_frames))
        if len(empty_frames) > 1:
            write_mcmeta(empty_rel, RAINBOW_LAMP_FRAMETIME)
        block_atlas_sources.append({"type": "single", "resource": empty_res})

    # 2) orthographic models per (shape, color): wick+shell vs empty shell
    for shape in SHAPES:
        for cname, _rgb, _key in COLORS:
            shell_res = "{}:block/shell_face_{}".format(NAMESPACE, cname)
            empty_res = "{}:block/shell_face_{}_empty".format(NAMESPACE, cname)
            base = "{}_{}".format(shape, cname)
            write_json(
                "assets/{}/models/item/{}_core.json".format(NAMESPACE, base),
                ortho_model_json(shape, shell_res, wick_res),
            )
            write_json(
                "assets/{}/models/item/{}_empty.json".format(NAMESPACE, base),
                ortho_model_json(shape, empty_res, None),
            )

    # 3) item definitions: override each backing vanilla glass (grouped because
    #    white_stained_glass is shared by white and rainbow)
    groups = {}
    for cname, _rgb, vanilla in COLORS:
        groups.setdefault(vanilla, []).append(cname)

    for vanilla, cnames in groups.items():
        cases = []
        for shape in SHAPES:
            cases.append({
                "when": "{}:{}".format(NAMESPACE, shape),
                "model": color_choice(shape, cnames),
            })
        # vanilla backing item id, e.g. "white_stained_glass" / "glass"
        vanilla_id = vanilla.split(":")[1]
        write_json(
            "assets/minecraft/items/{}.json".format(vanilla_id),
            item_definition(cases, "minecraft:block/{}".format(vanilla_id)),
        )

    # 4) illumar (荧光粉) icons: vanilla glowstone-dust base recoloured per
    #    dye, with a ProjectRed-style pastel outline; then override each
    #    backing dye item definition, scoped by custom_model_data[0] = Rebar
    #    item key (illumar_<color>).
    illumar_images = {}
    illumar_by_dye = {}
    rainbow_illumar_frames = []
    rgb_by_color = {c: rgb for c, rgb, _k in COLORS}
    for cname, dye in ILLUMAR_COLORS:
        if cname == "rainbow":
            # animated hue sweep: one strip, frame 0 == static icon
            frames = [
                draw_illumar(rgb_by_color[cname], cname,
                             phase=i / float(ILLUMAR_RAINBOW_FRAMES))
                for i in range(ILLUMAR_RAINBOW_FRAMES)
            ]
            rainbow_illumar_frames = frames
            img = stack_frames(frames)
            illumar_images[cname] = frames[0]
        else:
            img = draw_illumar(rgb_by_color[cname], cname)
            illumar_images[cname] = img
        tex_name = "illumar_{}".format(cname)
        tex_res = "{}:item/{}".format(NAMESPACE, tex_name)
        tex_rel = "assets/{}/textures/item/{}.png".format(NAMESPACE, tex_name)
        write_png(tex_rel, img)
        if cname == "rainbow":
            write_mcmeta(tex_rel, ILLUMAR_RAINBOW_FRAMETIME, interpolate=True)
        item_atlas_sources.append({"type": "single", "resource": tex_res})
        write_json(
            "assets/{}/models/item/{}.json".format(NAMESPACE, tex_name),
            {
                "parent": "minecraft:item/generated",
                "textures": {"layer0": tex_res},
            },
        )
        illumar_by_dye.setdefault(dye, []).append(cname)

    for dye, cnames in illumar_by_dye.items():
        cases = []
        for cname in cnames:
            cases.append({
                "when": "{}:illumar_{}".format(NAMESPACE, cname),
                "model": {
                    "type": "minecraft:model",
                    "model": "{}:item/illumar_{}".format(NAMESPACE, cname),
                },
            })
        dye_id = dye.split(":")[1]
        write_json(
            "assets/minecraft/items/{}.json".format(dye_id),
            item_definition(cases, "minecraft:item/{}".format(dye_id)),
        )

    # 5) guide navigation icons: override the fallback vanilla items only for
    #    our custom_model_data shape key, showing the white lamp with core model.
    #    Fallback keeps the vanilla item model (no-pack players + real items).
    guide_groups = {}
    for shape, vanilla in GUIDE_ICON_ITEMS.items():
        guide_groups.setdefault(vanilla, []).append(
            (shape, GUIDE_FALLBACK_MODELS[shape]))
    guide_groups.setdefault(ROOT_GUIDE_ICON_ITEM, []).append(
        (ROOT_GUIDE_ICON_SHAPE, ROOT_GUIDE_ICON_MODEL))

    for vanilla, entries in guide_groups.items():
        cases = []
        fallback_model = None
        for shape, fb_model in entries:
            fallback_model = fb_model
            cases.append({
                "when": "{}:{}".format(NAMESPACE, shape),
                "model": core_choice(shape, "white"),
            })
        vanilla_id = vanilla.split(":")[1]
        write_json(
            "assets/minecraft/items/{}.json".format(vanilla_id),
            item_definition(cases, fallback_model),
        )

    # 6) atlases: register our textures. The game merges atlas sources across
    # packs, so we list only ours (same as pylon-pack-generator). Vanilla stays.
    # Lamp models are block/block models -> block atlas; illumar is a flat
    # item/generated icon -> item atlas.
    write_json("assets/minecraft/atlases/blocks.json", {
        "sources": block_atlas_sources,
    })
    write_json("assets/minecraft/atlases/items.json", {
        "sources": item_atlas_sources,
    })

    # 7) pack metadata (format range copied from pylon-resource-pack, MC 26.3)
    write_json("pack.mcmeta", {
        "pack": {
            "description": PACK_NAME,
            "min_format": [75, 0],
            "max_format": [500, 0],
        }
    })

    # 8) pack icon: project icon (assets/icon-16x16.png), shown in the client
    #    resource-pack list; independent of the procedural material
    shutil.copyfile(ICON_PATH, os.path.join(BUILD, "pack.png"))

    # 9) zip it up (pack root files, no leading build folder)
    if os.path.exists(ZIP_PATH):
        os.remove(ZIP_PATH)
    with zipfile.ZipFile(ZIP_PATH, "w", zipfile.ZIP_DEFLATED) as zf:
        for root, _dirs, files in os.walk(BUILD):
            for name in files:
                full = os.path.join(root, name)
                arc = os.path.relpath(full, BUILD).replace(os.sep, "/")
                zf.write(full, arc)

    preview = build_preview(shell_images, empty_images, wick_img,
                            illumar_images, rainbow_lamp_frames,
                            rainbow_illumar_frames)

    print("Resource pack generated:")
    print("  ", os.path.relpath(ZIP_PATH, HERE))
    print("  ", os.path.relpath(BUILD, HERE), "(unpacked, for inspection)")
    print("Preview:")
    print("  ", os.path.relpath(preview, HERE))
    print("Shapes: {}  Colors: {}  States: 2 (core/empty)  Models: {}".format(
        len(SHAPES), len(COLORS), len(SHAPES) * len(COLORS) * 2))


if __name__ == "__main__":
    main()
