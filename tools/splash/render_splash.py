#!/usr/bin/env python3
# Yumeiro — Copyright (C) 2026 siamform
# Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
"""
r31 K v2 (owner-approved, 2 Dec 2026): renders Yumeiro's opening (app/src/main/res/raw/yumeiro_splash.mp4) as a short
story about discovering entertainment, entering a world of stories and bringing it all together through one play button.

  Act 1, discover: small lights of stories (posters, film frames, pages, notes, screens) wake up in the dark and drift.
  Act 2, enter: they spiral in with light trails and, one by one, become the crescent moon (it grows behind a soft,
         glowing front where they land).
  Act 3, together: three last lights become the corners of the play button, lines join them, it fills, presses, and a
         ring of light goes out. The clip settles on the exact still logo, then leaves (drifts forward and dissolves).

Drawn with cairo from the logo's own path data (ic_launch_moon), one frame per 1/60 s, on pure black: the app draws the
full-screen sky (SplashScreen.kt drawSky) and lighten-blends the clip onto it, so black shows the sky and no square shows.
Layout: a square of 360 dp at 2 px / dp; the mark's 288-unit canvas is 288 dp in the centre.

  python3 tools/splash/render_splash.py            # writes the mp4 (needs pycairo and ffmpeg with libx264)
  python3 tools/splash/render_splash.py --frames D # also keeps the PNG frames in D
"""
import math, os, shutil, subprocess, sys, tempfile
import cairo

FPS = 60
ANIM_MS, LEAVE_MS = 2000, 400
SIZE = 720
K = 4.8                      # mark units -> px
OX = 72 + 28.8               # (SIZE - MARK_PX) / 2 + SHIFT * k
MOON_C, MOON_R = (54.0, 54.0), 30.0
PLAY = [(61.5, 36.5), (61.5, 57.5), (78.5, 47.0)]
PLAY_C = ((61.5 + 61.5 + 78.5) / 3.0, 47.0)
MOON_COLORS = [(0xFF, 0xD5, 0x8A), (0xF0, 0xB4, 0x55), (0xD9, 0x83, 0x30)]
PLAY_COLORS = [(0xF5, 0xC4, 0x6B), (0xD9, 0x83, 0x30)]
GOLD = (0xF0 / 255, 0xB4 / 255, 0x55 / 255)
WARM = (0xFF / 255, 0xE4 / 255, 0xB0 / 255)
A_OUT0, A_OUT1 = math.degrees(math.atan2(66.29 - 54, 81.37 - 54)), 360 + math.degrees(math.atan2(24.13 - 54, 51.23 - 54))


def clamp(x, a=0.0, b=1.0): return min(max(x, a), b)
def phase(t, a, b): return clamp((t - a) / (b - a))
def ease_out(x): x = clamp(x); return 1 - (1 - x) ** 3
def ease_in_out(x): x = clamp(x); return 4 * x ** 3 if x < .5 else 1 - (-2 * x + 2) ** 3 / 2
def bell(x): return math.sin(clamp(x) * math.pi)
def back_out(x, s=1.9):
    x = clamp(x) - 1; return 1 + (s + 1) * x ** 3 + s * x ** 2
def px(p): return (OX + p[0] * K, OX + p[1] * K)


def rng(seed):
    def nxt():
        nonlocal seed
        seed = (seed * 1103515245 + 12345) & 0x7FFFFFFF
        return seed / 2147483647.0
    return nxt


# Story lights. Kinds: 0 poster, 1 film frame, 2 page, 3 note, 4 screen.
nxt = rng(0x5EED1)
N = 16
LIGHTS = []
for i in range(N):
    while True:
        a = nxt() * 2 * math.pi; r = 150 + nxt() * 190
        x, y = 360 + r * math.cos(a), 360 + r * math.sin(a)
        if 30 < x < 690 and 30 < y < 690: break
    land = A_OUT0 + (A_OUT1 - A_OUT0) * (i + 0.5) / N        # where on the moon's rim it lands
    LIGHTS.append(dict(x=x, y=y, kind=i % 5, size=1.35 + nxt() * 0.7, wake=0.02 + nxt() * 0.2, spin=(nxt() - .5) * 1.4,
                       land=land, arrive=0.36 + 0.26 * (i + 0.5) / N, tw=nxt() * 6.28))
# The three lights that become the play button.
PLAYERS = []
for j, (ang, r) in enumerate(((200, 300), (120, 310), (320, 290))):
    a = math.radians(ang)
    PLAYERS.append(dict(x=360 + r * math.cos(a), y=360 + r * math.sin(a), wake=0.06 + 0.05 * j, to=px(PLAY[j]),
                        arrive=0.66 + 0.025 * j))


def glyph(cr, kind, s, a):
    """A tiny lit symbol of a kind of story, centred at 0,0, about 22 px tall at s = 1."""
    cr.save(); cr.scale(s, s)
    cr.set_line_width(1.6); cr.set_line_cap(cairo.LINE_CAP_ROUND); cr.set_line_join(cairo.LINE_JOIN_ROUND)
    def rr(x, y, w, h, r):
        cr.new_sub_path(); cr.arc(x + w - r, y + r, r, -math.pi / 2, 0); cr.arc(x + w - r, y + h - r, r, 0, math.pi / 2)
        cr.arc(x + r, y + h - r, r, math.pi / 2, math.pi); cr.arc(x + r, y + r, r, math.pi, 3 * math.pi / 2); cr.close_path()
    cr.set_source_rgba(*WARM, 0.18 * a)
    if kind == 0:   # poster
        rr(-7, -10.5, 14, 21, 2.5); cr.fill_preserve(); cr.set_source_rgba(*GOLD, 0.9 * a); cr.stroke()
        cr.move_to(-4, 5); cr.line_to(4, 5); cr.stroke()
    elif kind == 1:  # film frame
        rr(-10, -7, 20, 14, 2); cr.fill_preserve(); cr.set_source_rgba(*GOLD, 0.9 * a); cr.stroke()
        for xx in (-6, -2, 2, 6):
            cr.rectangle(xx - .8, -5.5, 1.6, 1.6); cr.rectangle(xx - .8, 3.9, 1.6, 1.6)
        cr.fill()
    elif kind == 2:  # page
        rr(-7, -9.5, 14, 19, 1.5); cr.fill_preserve(); cr.set_source_rgba(*GOLD, 0.9 * a); cr.stroke()
        for yy in (-4.5, -1, 2.5): cr.move_to(-3.8, yy); cr.line_to(3.8, yy)
        cr.stroke()
    elif kind == 3:  # note
        cr.set_source_rgba(*GOLD, 0.9 * a)
        cr.move_to(-2, 6); cr.line_to(-2, -8); cr.line_to(6, -10); cr.line_to(6, 4); cr.stroke()
        cr.arc(-4.5, 6.5, 2.8, 0, 2 * math.pi); cr.fill(); cr.arc(3.5, 4.5, 2.8, 0, 2 * math.pi); cr.fill()
    else:            # screen
        rr(-10, -7.5, 20, 13, 2); cr.fill_preserve(); cr.set_source_rgba(*GOLD, 0.9 * a); cr.stroke()
        cr.move_to(-4, 8.5); cr.line_to(4, 8.5); cr.stroke()
    cr.restore()


def halo(cr, x, y, r, a, col=GOLD):
    if a <= 0.003: return
    g = cairo.RadialGradient(x, y, 0, x, y, r)
    g.add_color_stop_rgba(0, *col, a); g.add_color_stop_rgba(1, *col, 0)
    cr.set_source(g); cr.arc(x, y, r, 0, 2 * math.pi); cr.fill()


def spark(cr, x, y, r, a):
    halo(cr, x, y, r * 4, 0.35 * a); halo(cr, x, y, r * 1.6, 0.9 * a, WARM)
    cr.set_source_rgba(1, 0.97, 0.9, a); cr.arc(x, y, r * 0.55, 0, 2 * math.pi); cr.fill()


def moon_path(cr):
    def arc(x1, y1, r, large, sweep, x2, y2):
        dx, dy = (x1 - x2) / 2, (y1 - y2) / 2; d2 = dx * dx + dy * dy; R = max(r, math.sqrt(d2))
        k = math.sqrt(max(R * R - d2, 0) / d2) * (-1 if large == sweep else 1)
        cx, cy = (x1 + x2) / 2 + k * dy, (y1 + y2) / 2 - k * dx
        (cr.arc if sweep else cr.arc_negative)(cx, cy, R, math.atan2(y1 - cy, x1 - cx), math.atan2(y2 - cy, x2 - cx))
    cr.move_to(81.37, 66.29); arc(81.37, 66.29, 30, 1, 1, 51.23, 24.13); arc(51.23, 24.13, 26, 0, 0, 81.37, 66.29)
    cr.close_path()


def grad(stops, x0, y0, x1, y1, a):
    g = cairo.LinearGradient(x0, y0, x1, y1)
    for o, c in stops: g.add_color_stop_rgba(o, c[0] / 255, c[1] / 255, c[2] / 255, a)
    return g


def path_pos(L, t, start, to):
    """Spiral from the light's place to `to`, arriving at L['arrive']."""
    p = ease_in_out(phase(t, L["arrive"] - 0.2, L["arrive"]))
    cx, cy = 360, 360
    a0 = math.atan2(L["y"] - cy, L["x"] - cx); r0 = math.hypot(L["x"] - cx, L["y"] - cy)
    a1 = math.atan2(to[1] - cy, to[0] - cx); r1 = math.hypot(to[0] - cx, to[1] - cy)
    while a1 < a0: a1 += 2 * math.pi
    a1 += 0 if a1 - a0 > 1.2 else 2 * math.pi
    drift = 6 * math.sin(t * 5 + L.get("tw", 0))
    a = a0 + (a1 - a0) * p; r = r0 + (r1 - r0) * p
    return cx + r * math.cos(a) + drift * (1 - p), cy + r * math.sin(a) - 10 * t * (1 - p), p


def draw(cr, t, leave=0.0):
    cr.set_source_rgb(0, 0, 0); cr.paint()
    lv = ease_out(leave); fade = 1 - ease_out(phase(leave, 0, 0.7))
    cr.save(); cr.translate(360, 360); cr.scale(1 + 0.3 * lv, 1 + 0.3 * lv); cr.translate(-360, -360)

    # Act 2: how much of the moon the lights have made.
    reveal = ease_in_out(phase(t, 0.34, 0.64))
    settle = phase(t, 0.62, 0.74)
    if reveal > 0:
        mc = px(MOON_C)
        halo(cr, mc[0], mc[1], MOON_R * K * 1.9, (0.12 + 0.22 * bell(phase(t, 0.6, 1.0)) + 0.1 * settle) * fade)
        cr.save()
        cr.translate(OX, OX); cr.scale(K, K)
        # The rim sector that is made so far (it fills behind the landing lights).
        a_end = A_OUT0 - 30 + (A_OUT1 - A_OUT0 + 60) * reveal
        a = (0.55 + 0.45 * settle) * fade
        src = grad(list(zip((0, .55, 1), MOON_COLORS)), 24, 84, 84, 24, 1.0)
        def wedge(a0, a1, alpha):
            cr.save(); cr.move_to(*MOON_C)
            cr.arc(MOON_C[0], MOON_C[1], MOON_R * 1.6, math.radians(a0), math.radians(a1)); cr.close_path(); cr.clip()
            moon_path(cr); cr.set_source(src); cr.clip(); cr.paint_with_alpha(alpha); cr.restore()
        if reveal >= 1: wedge(A_OUT0 - 60, A_OUT1 + 60, a)
        else:
            FEATHER, STEPS = 40.0, 20
            wedge(A_OUT0 - 60, a_end - FEATHER, a)
            for k in range(STEPS):   # a soft, glowing front instead of a straight cut
                b0 = a_end - FEATHER + FEATHER * k / STEPS
                wedge(b0, b0 + FEATHER / STEPS + 0.3, a * (1 - (k + 0.5) / STEPS) ** 1.4)
        cr.restore()
        if 0 < reveal < 1:   # the bright edge where it is being made
            ang = math.radians(a_end - 22); r = MOON_R * K * 0.93
            spark(cr, mc[0] + r * math.cos(ang), mc[1] + r * math.sin(ang), 7, 0.9 * fade)

    # Act 1 + 2: the story lights.
    for L in LIGHTS:
        wake = ease_out(phase(t, L["wake"], L["wake"] + 0.14))
        if wake <= 0: continue
        ang = math.radians(L["land"]); r = MOON_R * K
        to = (px(MOON_C)[0] + r * math.cos(ang), px(MOON_C)[1] + r * math.sin(ang))
        x, y, p = path_pos(L, t, None, to)
        if p >= 1: continue
        tw = 0.75 + 0.25 * math.sin(t * 18 + L["tw"])
        a = wake * tw * (1 - phase(p, 0.85, 1.0)) * fade
        # light trail while it travels
        if p > 0.02:
            for k in range(1, 7):
                xx, yy, pp = path_pos(L, t - k * 0.008, None, to)
                halo(cr, xx, yy, 9 - k, 0.22 * a * (1 - k / 7) * min(p * 4, 1))
        halo(cr, x, y, 30 * L["size"], 0.22 * a)
        cr.save(); cr.translate(x, y); cr.rotate(L["spin"] * (0.3 + t) + p * 2.5)
        glyph(cr, L["kind"], L["size"] * (1 - 0.6 * p), a)
        cr.restore()
        if p > 0.9: spark(cr, x, y, 4, a)

    # Act 3: the play button, from three lights.
    corners = []
    for j, Pl in enumerate(PLAYERS):
        wake = ease_out(phase(t, Pl["wake"], Pl["wake"] + 0.14))
        x, y, p = path_pos(Pl, t, None, Pl["to"])
        corners.append((x, y, p, wake))
    edges = phase(t, 0.7, 0.76)
    fill = phase(t, 0.74, 0.86)
    if edges > 0:
        cr.save(); cr.set_line_width(3.2); cr.set_line_cap(cairo.LINE_CAP_ROUND)
        cr.set_source_rgba(*WARM, 0.9 * (1 - fill) * fade)
        for j in range(3):
            (x1, y1, _, _), (x2, y2, _, _) = corners[j], corners[(j + 1) % 3]
            e = ease_out(edges)
            cr.move_to(x1, y1); cr.line_to(x1 + (x2 - x1) * e, y1 + (y2 - y1) * e); cr.stroke()
        cr.restore()
    if fill > 0:
        pc = px(PLAY_C)
        s = 0.86 + 0.14 * back_out(fill) if fill < 1 else 1.0
        press = 1 - 0.1 * bell(phase(t, 0.84, 0.94))
        s *= press
        cr.save(); cr.translate(OX, OX); cr.scale(K, K)
        cr.translate(*PLAY_C); cr.scale(s, s); cr.translate(-PLAY_C[0], -PLAY_C[1])
        cr.move_to(*PLAY[0]); cr.line_to(*PLAY[1]); cr.line_to(*PLAY[2]); cr.close_path()
        cr.set_source(grad([(0, PLAY_COLORS[0]), (1, PLAY_COLORS[1])], 60, 34, 80, 58, ease_out(fill) * fade))
        cr.fill_preserve(); cr.set_line_width(5); cr.set_line_join(cairo.LINE_JOIN_ROUND); cr.stroke()
        cr.restore()
    for (x, y, p, wake) in corners:
        if wake <= 0: continue
        a = wake * (1 - phase(t, 0.76, 0.84)) * fade
        if a <= 0: continue
        spark(cr, x, y, 4.5 + 2 * p, a)

    # The press sends a ring of light out, and the whole mark breathes once.
    ring = phase(t, 0.85, 1.0)
    if 0 < ring < 1:
        pc = px(PLAY_C); r = 40 + 330 * ease_out(ring)
        cr.set_line_width(2 + 6 * (1 - ring)); cr.set_source_rgba(*WARM, 0.45 * (1 - ring) ** 1.5 * fade)
        cr.arc(pc[0], pc[1], r, 0, 2 * math.pi); cr.stroke()
        halo(cr, pc[0], pc[1], 120, 0.35 * bell(phase(t, 0.84, 1.0)) * fade, WARM)
    cr.restore()


def main():
    keep = sys.argv[sys.argv.index("--frames") + 1] if "--frames" in sys.argv else None
    out = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main", "res", "raw", "yumeiro_splash.mp4")
    tmp = tempfile.mkdtemp()
    n_anim, n_leave = ANIM_MS * FPS // 1000, LEAVE_MS * FPS // 1000
    surf = cairo.ImageSurface(cairo.FORMAT_RGB24, SIZE, SIZE)
    for i in range(n_anim + n_leave + 1):
        t, p = (i / n_anim, 0.0) if i <= n_anim else (1.0, (i - n_anim) / n_leave)
        draw(cairo.Context(surf), t, p)
        surf.write_to_png(os.path.join(tmp, f"f{i:03d}.png"))
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-framerate", str(FPS), "-i", os.path.join(tmp, "f%03d.png"),
                    "-c:v", "libx264", "-profile:v", "baseline", "-level", "3.1", "-pix_fmt", "yuv420p",
                    "-color_range", "tv", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
                    "-crf", "23", "-preset", "veryslow", "-g", str(FPS), "-movflags", "+faststart", "-an",
                    "-metadata", "title=Yumeiro opening", os.path.abspath(out)], check=True)
    if keep:
        os.makedirs(keep, exist_ok=True)
        for f in os.listdir(tmp): shutil.copy(os.path.join(tmp, f), keep)
    shutil.rmtree(tmp)
    print(os.path.abspath(out), os.path.getsize(out), "bytes,", n_anim + n_leave + 1, "frames")


if __name__ == "__main__":
    main()
