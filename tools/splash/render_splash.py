#!/usr/bin/env python3
# Yumeiro — Copyright (C) 2026 siamform
# Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
"""
r28 item 10: renders Yumeiro's opening as a short video (app/src/main/res/raw/yumeiro_splash.mp4).

The motion is the B17 opening (ui/components/YuMark.kt YuMarkFrame.press + ui/screens/splash/SplashScreen.kt
SplashMotion.at / leave), drawn from the logo's own path data with cairo, one frame per 1/60 s, on a fixed night sky,
so the splash looks the same in every theme and costs the app one hardware video decode instead of a Compose canvas
animation on the main thread while Home composes underneath.

  python3 tools/splash/render_splash.py            # writes the mp4 (needs pycairo and ffmpeg with libx264)
  python3 tools/splash/render_splash.py --frames D # also keeps the PNG frames in D

Layout: the clip is a square of VIEW_DP (360 dp) at 2 px / dp. The mark's 288-unit canvas is 288 dp in the centre,
exactly where the Android 12+ system splash draws ic_launch_moon, so the first frame continues the system splash.
The edges are pure black (#000000), which survives YUV encoding exactly, so the square never shows on the page.
"""
import math, os, shutil, subprocess, sys, tempfile
import cairo

FPS = 60
ANIM_MS, LEAVE_MS = 1300, 400          # SplashTiming.ANIM_MS / LEAVE_MS
VIEW_DP, PX_PER_DP = 360, 2
SIZE = VIEW_DP * PX_PER_DP              # 720 px
MARK_PX = 288 * PX_PER_DP               # the 288-unit canvas
BG = (0, 0, 0)

CANVAS, SCALE, SHIFT = 288.0, 2.4, 14.4
MOON_C, MOON_R = (54.0, 54.0), 30.0
PLAY = [(61.5, 36.5), (61.5, 57.5), (78.5, 47.0)]
PLAY_C = ((61.5 + 61.5 + 78.5) / 3.0, 47.0)
MOON_COLORS = [(0xFF, 0xD5, 0x8A), (0xF0, 0xB4, 0x55), (0xD9, 0x83, 0x30)]
MOON_STOPS = [0.0, 0.55, 1.0]
PLAY_COLORS = [(0xF5, 0xC4, 0x6B), (0xD9, 0x83, 0x30)]
ORBIT_DEG, PUSH, RISE_DP = 38.0, 6.0, 8.0


def ease(t): x = min(max(t, 0.0), 1.0); return 1 - (1 - x) ** 3
def bell(t): x = min(max(t, 0.0), 1.0); return math.sin(x * math.pi)
def phase(t, a, b): return min(max((t - a) / (b - a), 0.0), 1.0)


def press(t):
    sway, pr, push = phase(t, 0.04, 0.78), phase(t, 0.0, 0.5), phase(t, 0.4, 0.95)
    return dict(moon=1.0, play=1.0, glow=bell(phase(t, 0.15, 1.0)), play_scale=1 - 0.16 * bell(pr),
                moon_turn=-ORBIT_DEG * 0.5 * bell(sway) * (1 - 0.55 * sway), play_dx=PUSH * bell(push), alpha=1.0)


def at(t):
    m = press(phase(t, 0.08, 0.5))
    m["glow"] = max(m["glow"], 0.45 * bell(phase(t, 0.45, 1.0)))
    return dict(mark=m, rise=RISE_DP * ease(t), wash=0.6 * ease(phase(t, 0.0, 0.7)), sky=1.0, scale=1.0)


def leave(f, p):
    if p <= 0: return f
    e, fade = ease(p), 1 - ease(phase(p, 0.0, 0.7))
    m = dict(f["mark"])
    m.update(moon_turn=m["moon_turn"] + 26 * e, play_dx=m["play_dx"] + 14 * e, glow=m["glow"] * fade, alpha=fade)
    return dict(f, mark=m, scale=1 + 0.32 * e, sky=fade)


def stars():
    seed = 0x2545F491
    def nxt():
        nonlocal seed
        seed = (seed * 1103515245 + 12345) & 0x7FFFFFFF
        return seed / 2147483647.0
    out = []
    while len(out) < 18:
        x, y = nxt(), nxt() * 0.9
        dx, dy = x - 0.5, y - 0.45
        if dx * dx + dy * dy < 0.045: continue
        out.append((x, y, 1 + nxt() * 1.3, nxt() * 0.55))
    return out


STARS = stars()


def star_alpha(s, t):
    p = phase(t, s[3], s[3] + 0.45)
    return min(max(0.25 * ease(p) + 0.55 * bell(p), 0.0), 1.0)


def svg_arc(cr, x1, y1, rx, large, sweep, x2, y2):
    """SVG elliptical arc (circular here) from (x1, y1) to (x2, y2) as a cairo arc."""
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    d2 = dx * dx + dy * dy
    r = max(rx, math.sqrt(d2))
    k = math.sqrt(max(r * r - d2, 0) / d2) * (-1 if large == sweep else 1)
    cx, cy = (x1 + x2) / 2 + k * (dy), (y1 + y2) / 2 + k * (-dx)
    a1, a2 = math.atan2(y1 - cy, x1 - cx), math.atan2(y2 - cy, x2 - cx)
    (cr.arc if sweep else cr.arc_negative)(cx, cy, r, a1, a2)


def moon_path(cr):
    cr.move_to(81.37, 66.29)
    svg_arc(cr, 81.37, 66.29, 30, 1, 1, 51.23, 24.13)
    svg_arc(cr, 51.23, 24.13, 26, 0, 0, 81.37, 66.29)
    cr.close_path()


def linear(stops, x0, y0, x1, y1, alpha):
    g = cairo.LinearGradient(x0, y0, x1, y1)
    for o, c in stops: g.add_color_stop_rgba(o, c[0] / 255, c[1] / 255, c[2] / 255, alpha)
    return g


def draw(cr, f, t):
    cr.set_source_rgb(*BG); cr.paint()
    c = SIZE / 2
    edge = lambda x, y: min(1.0, min(x, y, SIZE - x, SIZE - y) / (SIZE * 0.12))  # soft fade to the black edges
    # Twilight wash: a low amber glow under the mark, gone well before the edges (no visible square).
    if f["wash"] > 0 and f["sky"] > 0:
        g = cairo.RadialGradient(c, SIZE * 0.86, 0, c, SIZE * 0.86, SIZE * 0.5)
        a = 0.22 * f["wash"] * f["sky"]
        g.add_color_stop_rgba(0, 0xF0 / 255, 0xB4 / 255, 0x55 / 255, a)
        g.add_color_stop_rgba(1, 0xF0 / 255, 0xB4 / 255, 0x55 / 255, 0)
        cr.set_source(g); cr.paint()
    rise = 10 * PX_PER_DP
    for s in STARS:
        x, y = s[0] * SIZE, s[1] * SIZE - rise * t
        a = star_alpha(s, t) * f["sky"] * edge(x, y)
        if a <= 0: continue
        r, g_, b = MOON_COLORS[0]
        cr.set_source_rgba(r / 255, g_ / 255, b / 255, a)
        cr.arc(x, y, s[2] * PX_PER_DP, 0, 2 * math.pi); cr.fill()
    m = f["mark"]
    if m["alpha"] <= 0: return
    cr.save()
    # graphicsLayer of the 288 dp box: rise and leave-scale about its centre.
    cr.translate(c, c - f["rise"] * PX_PER_DP); cr.scale(f["scale"], f["scale"]); cr.translate(-MARK_PX / 2, -MARK_PX / 2)
    k = MARK_PX / CANVAS
    cr.translate(SHIFT * k, SHIFT * k); cr.scale(SCALE * k, SCALE * k)
    if m["glow"] > 0:
        g = cairo.RadialGradient(MOON_C[0], MOON_C[1], 0, MOON_C[0], MOON_C[1], MOON_R * 1.9)
        a = min(max(m["glow"] * m["alpha"], 0), 1)
        g.add_color_stop_rgba(0, 0xF0 / 255, 0xB4 / 255, 0x55 / 255, 0.34 * a)
        g.add_color_stop_rgba(1, 0xF0 / 255, 0xB4 / 255, 0x55 / 255, 0)
        cr.set_source(g); cr.arc(MOON_C[0], MOON_C[1], MOON_R * 1.9, 0, 2 * math.pi); cr.fill()
    cr.save()
    cr.translate(*MOON_C); cr.rotate(math.radians(m["moon_turn"])); cr.translate(-MOON_C[0], -MOON_C[1])
    moon_path(cr)
    cr.set_source(linear(list(zip(MOON_STOPS, MOON_COLORS)), 24, 84, 84, 24, m["alpha"])); cr.fill()
    cr.restore()
    s = (0.55 + 0.45 * m["play"]) * m["play_scale"]
    dx = (1 - m["play"]) * -8 + m["play_dx"]
    cr.save()
    cr.translate(dx, 0); cr.translate(*PLAY_C); cr.scale(s, s); cr.translate(-PLAY_C[0], -PLAY_C[1])
    cr.move_to(*PLAY[0]); cr.line_to(*PLAY[1]); cr.line_to(*PLAY[2]); cr.close_path()
    src = linear([(0, PLAY_COLORS[0]), (1, PLAY_COLORS[1])], 60, 34, 80, 58, m["play"] * m["alpha"])
    cr.set_source(src); cr.fill_preserve()
    cr.set_line_width(5); cr.set_line_join(cairo.LINE_JOIN_ROUND); cr.set_line_cap(cairo.LINE_CAP_ROUND); cr.stroke()
    cr.restore()
    cr.restore()


def main():
    keep = sys.argv[sys.argv.index("--frames") + 1] if "--frames" in sys.argv else None
    out = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main", "res", "raw", "yumeiro_splash.mp4")
    tmp = tempfile.mkdtemp()
    n_anim, n_leave = ANIM_MS * FPS // 1000, LEAVE_MS * FPS // 1000
    surf = cairo.ImageSurface(cairo.FORMAT_RGB24, SIZE, SIZE)
    for i in range(n_anim + n_leave + 1):
        if i <= n_anim: t, p = i / n_anim, 0.0
        else: t, p = 1.0, (i - n_anim) / n_leave
        cr = cairo.Context(surf)
        draw(cr, leave(at(t), p), t)
        surf.write_to_png(os.path.join(tmp, f"f{i:03d}.png"))
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-framerate", str(FPS), "-i", os.path.join(tmp, "f%03d.png"),
                    "-c:v", "libx264", "-profile:v", "baseline", "-level", "3.1", "-pix_fmt", "yuv420p",
                    "-color_range", "tv", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
                    "-crf", "24", "-preset", "veryslow", "-g", str(FPS), "-movflags", "+faststart", "-an",
                    "-metadata", "title=Yumeiro opening", os.path.abspath(out)], check=True)
    if keep:
        os.makedirs(keep, exist_ok=True)
        for f in os.listdir(tmp): shutil.copy(os.path.join(tmp, f), keep)
    shutil.rmtree(tmp)
    print(os.path.abspath(out), os.path.getsize(out), "bytes,", n_anim + n_leave + 1, "frames")


if __name__ == "__main__":
    main()
