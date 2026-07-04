#!/usr/bin/env python3
"""
OFFLINE PREVIEW of the cracked-glass look for the "breaking_minecraft" mod.

The mod itself generates its cracks procedurally at runtime (see
src/client/.../ShatterOverlayTexture.java) and ships no PNGs. This script
renders the same kind of crack stages to disk so the design can be tweaked and
eyeballed outside the game.

Each stage is a full-screen RGBA texture. The stages are *cumulative*: every
stage contains all of the cracks of the previous one plus new damage, so that
fading from one stage to the next reads as the glass continuing to break rather
than as a different image swapping in.

Progression (matches the design brief):
    stage_0  a single hairline crack
    stage_1  a few more cracks spreading from the first impact
    stage_2  the first real "punch" - a radial bullet-hole shatter
    stage_3  a second impact and a spreading web of cracks
    stage_4  heavy shatter over most of the screen, the centre begins to clear
    stage_5  fully shattered; the centre pane is knocked out (transparent hole)
             so you can see straight through to the game

The output is written to
    src/main/resources/assets/breaking_minecraft/textures/gui/shatter/
"""

import math
import os
import random

from PIL import Image, ImageChops, ImageDraw, ImageFilter

W, H = 1280, 720
CX, CY = W * 0.5, H * 0.46  # first impact point, slightly above centre
OUT_DIR = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "src", "main", "resources", "assets", "breaking_minecraft",
    "textures", "gui", "shatter",
)

# Crack colours. Glass cracks read as a bright sharp core with a darker fracture
# line beside it (the refractive edge) and a soft glow.
CORE = (255, 255, 255)
EDGE = (18, 24, 34)
GLOW = (180, 205, 230)


def lerp(a, b, t):
    return a + (b - a) * t


def jitter_point(x, y, amount):
    return x + random.uniform(-amount, amount), y + random.uniform(-amount, amount)


def draw_crack_segment(layers, p0, p1, width, alpha):
    """Draw a single fracture segment onto the (glow, edge, core) draw layers."""
    glow_d, edge_d, core_d = layers
    # soft glow underneath
    glow_d.line([p0, p1], fill=GLOW + (int(alpha * 0.35),), width=int(width + 5))
    # dark refractive edge, offset by a pixel for a faux-3D bevel
    edge_d.line(
        [(p0[0] + 1, p0[1] + 1), (p1[0] + 1, p1[1] + 1)],
        fill=EDGE + (int(alpha * 0.9),),
        width=max(1, int(width + 1)),
    )
    # bright core
    core_d.line([p0, p1], fill=CORE + (int(alpha),), width=max(1, int(width)))


def draw_crack(layers, start, angle, length, width, alpha, branch_depth, segs=10):
    """A crack that wanders, tapers and occasionally branches."""
    x, y = start
    seg_len = length / segs
    a = angle
    for i in range(segs):
        a += random.uniform(-0.18, 0.18)
        nx = x + math.cos(a) * seg_len
        ny = y + math.sin(a) * seg_len
        t = i / segs
        w = max(1.0, width * (1.0 - t))          # taper towards the tip
        al = alpha * (1.0 - 0.55 * t)
        draw_crack_segment(layers, (x, y), (nx, ny), w, al)
        # branch off now and then
        if branch_depth > 0 and random.random() < 0.16:
            draw_crack(
                layers, (nx, ny),
                a + random.choice((-1, 1)) * random.uniform(0.5, 1.1),
                length * random.uniform(0.3, 0.55),
                w * 0.7, al * 0.8, branch_depth - 1,
                max(4, segs - 3),
            )
        x, y = nx, ny
    return (x, y)


def draw_ring(layers, center, radius, alpha, jitter, points=14):
    """A broken concentric ring of fracture, as around a bullet hole."""
    cx, cy = center
    pts = []
    for i in range(points + 1):
        ang = (i / points) * math.tau
        r = radius * (1.0 + random.uniform(-jitter, jitter))
        pts.append((cx + math.cos(ang) * r, cy + math.sin(ang) * r))
    for i in range(len(pts) - 1):
        if random.random() < 0.82:  # leave occasional gaps in the ring
            draw_crack_segment(layers, pts[i], pts[i + 1],
                               random.uniform(1.2, 2.4), alpha)


def impact(layers, center, n_radials, max_len, rings, alpha):
    """A full impact site: radial cracks plus broken concentric rings."""
    base = random.uniform(0, math.tau)
    for i in range(n_radials):
        ang = base + (i / n_radials) * math.tau + random.uniform(-0.15, 0.15)
        draw_crack(
            layers, center, ang,
            max_len * random.uniform(0.55, 1.0),
            random.uniform(2.0, 3.4), alpha,
            branch_depth=2,
        )
    for r in range(rings):
        draw_ring(layers, center,
                  max_len * (0.12 + 0.16 * r) * random.uniform(0.85, 1.15),
                  alpha * 0.85, jitter=0.14)
    # a little crushed-glass speckle right at the point of impact
    glow_d, edge_d, core_d = layers
    for _ in range(40):
        px, py = jitter_point(center[0], center[1], max_len * 0.06)
        s = random.uniform(0.6, 1.8)
        core_d.ellipse([px - s, py - s, px + s, py + s],
                       fill=CORE + (int(alpha * random.uniform(0.4, 0.9)),))


def web(layers, region, count, alpha):
    """A spreading web of interconnecting cracks across a region."""
    x0, y0, x1, y1 = region
    nodes = [(random.uniform(x0, x1), random.uniform(y0, y1)) for _ in range(count)]
    for nx, ny in nodes:
        for _ in range(random.randint(2, 4)):
            draw_crack(layers, (nx, ny), random.uniform(0, math.tau),
                       random.uniform(60, 220), random.uniform(1.0, 2.2),
                       alpha * random.uniform(0.5, 0.9), branch_depth=1, segs=7)


def new_layers():
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    edge = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    core = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    return (glow, edge, core), (ImageDraw.Draw(glow), ImageDraw.Draw(edge),
                                ImageDraw.Draw(core))


def punch_hole_shards(out, center, radius):
    """Draw a rim of bright shards around a knocked-out hole, on top of the
    already-cleared overlay, so the empty pane reads as 'blown out' glass."""
    d = ImageDraw.Draw(out)
    cx, cy = center
    # a broken ring riding the rim
    pts = []
    for i in range(33):
        ang = (i / 32) * math.tau
        r = radius * (1.0 + random.uniform(-0.05, 0.08))
        pts.append((cx + math.cos(ang) * r, cy + math.sin(ang) * r))
    for i in range(len(pts) - 1):
        if random.random() < 0.8:
            d.line([pts[i], pts[i + 1]], fill=CORE + (235,), width=2)
    # short shards spitting outward from the rim
    n = max(14, int(radius / 7))
    for i in range(n):
        ang = (i / n) * math.tau + random.uniform(-0.1, 0.1)
        r0 = radius * random.uniform(0.97, 1.04)
        r1 = r0 + random.uniform(18, 70)
        p0 = (cx + math.cos(ang) * r0, cy + math.sin(ang) * r0)
        p1 = (cx + math.cos(ang) * r1, cy + math.sin(ang) * r1)
        d.line([p0, p1], fill=CORE + (220,), width=2)
        d.line([(p0[0] + 1, p0[1] + 1), (p1[0] + 1, p1[1] + 1)],
               fill=EDGE + (180,), width=1)


def composite(imgs, clear_hole=None):
    """Flatten the glow/edge/core crack layers into one transparent overlay and,
    optionally, knock a see-through hole through the middle.

    There is deliberately *no* full-pane tint: the pane is invisible until it
    cracks, so stacking/cross-fading stages never washes out (desaturates) the
    game behind it."""
    glow, edge, core = imgs
    glow = glow.filter(ImageFilter.GaussianBlur(1.3))
    out = Image.new("RGBA", (W, H), (0, 0, 0, 0))

    out = Image.alpha_composite(out, glow)
    out = Image.alpha_composite(out, edge)
    out = Image.alpha_composite(out, core)

    if clear_hole is not None:
        cx, cy, radius, feather = clear_hole
        mask = Image.new("L", (W, H), 0)
        md = ImageDraw.Draw(mask)
        # irregular knocked-out shape rather than a perfect circle
        pts = []
        for i in range(24):
            ang = (i / 24) * math.tau
            r = radius * (1.0 + random.uniform(-0.16, 0.16))
            pts.append((cx + math.cos(ang) * r, cy + math.sin(ang) * r))
        md.polygon(pts, fill=255)
        mask = mask.filter(ImageFilter.GaussianBlur(feather))
        # erase every crack inside the hole -> you see straight through to the game
        keep = mask.point(lambda v: 255 - v)
        new_alpha = ImageChops.multiply(out.getchannel("A"), keep)
        out.putalpha(new_alpha)
        # then draw fresh shards around the rim so the hole has a torn edge
        punch_hole_shards(out, (cx, cy), radius)
    return out


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    random.seed(7)  # deterministic so the stages stay cumulative

    # We build damage incrementally on persistent layers, snapshotting at each
    # stage, so every stage is a strict superset of the previous one (in the
    # cracks) while the centre is progressively knocked out in the late stages.
    imgs, layers = new_layers()

    second_impact = (W * 0.30, H * 0.62)
    third_impact = (W * 0.72, H * 0.34)

    def snapshot(idx, clear_hole=None):
        # compositing copies the layers, so we can keep drawing afterwards
        snap = composite((imgs[0].copy(), imgs[1].copy(), imgs[2].copy()),
                         clear_hole)
        path = os.path.join(OUT_DIR, f"stage_{idx}.png")
        snap.save(path)
        print("wrote", path, snap.size)

    # stage 0 - a single hairline crack
    draw_crack(layers, (CX, CY), random.uniform(0, math.tau),
               240, 2.2, 200, branch_depth=1)
    snapshot(0)

    # stage 1 - a few more cracks from the first impact
    for _ in range(4):
        draw_crack(layers, (CX, CY), random.uniform(0, math.tau),
                   random.uniform(180, 340), 2.4, 220, branch_depth=2)
    snapshot(1)

    # stage 2 - the first real punch: a radial shatter at the impact
    impact(layers, (CX, CY), n_radials=11, max_len=300, rings=3, alpha=235)
    snapshot(2)

    # stage 3 - a second impact and a spreading web
    impact(layers, second_impact, n_radials=9, max_len=260, rings=2, alpha=230)
    web(layers, (W * 0.1, H * 0.1, W * 0.9, H * 0.9), count=10, alpha=170)
    snapshot(3)

    # stage 4 - heavy shatter over most of the screen, the centre starts to open
    impact(layers, third_impact, n_radials=10, max_len=280, rings=3, alpha=235)
    web(layers, (0, 0, W, H), count=22, alpha=190)
    snapshot(4, clear_hole=(CX, CY, 150, 38))

    # stage 5 - fully shattered, centre pane knocked clean out (see-through)
    web(layers, (0, 0, W, H), count=40, alpha=210)
    for corner in ((W * 0.12, H * 0.15), (W * 0.88, H * 0.2),
                   (W * 0.15, H * 0.85), (W * 0.85, H * 0.82)):
        impact(layers, corner, n_radials=8, max_len=240, rings=2, alpha=225)
    snapshot(5, clear_hole=(CX, CY, 250, 52))



if __name__ == "__main__":
    main()
