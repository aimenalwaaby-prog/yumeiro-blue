#!/usr/bin/env python3
# Yumeiro — Copyright (C) 2026 siamform
# Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
"""
r31c S (item 10, minimal, AnymeX-like): renders Yumeiro's opening (app/src/main/res/raw/yumeiro_splash.mp4) as one calm
logo animation, nothing else on screen (v2's story lights, trails and sparks are gone).

  Moonrise: a point of light wakes on the rim and traces the crescent once; the moon fills in behind its soft front.
  Play: the triangle glides in along its play axis and lands with a small overshoot.
  Press: it presses once like a button and one soft ring of light goes out. It settles on the exact still logo, then
         leaves (drifts forward and dissolves).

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


def halo(cr, x, y, r, a, col=GOLD):
    if a <= 0.003: return
    g = cairo.RadialGradient(x, y, 0, x, y, r)
    g.add_color_stop_rgba(0, *col, a); g.add_color_stop_rgba(1, *col, 0)
    cr.set_source(g); cr.arc(x, y, r, 0, 2 * math.pi); cr.fill()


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


def draw(cr, t, leave=0.0):
    cr.set_source_rgb(0, 0, 0); cr.paint()
    lv = ease_out(leave); fade = 1 - ease_out(phase(leave, 0, 0.7))
    cr.save(); cr.translate(360, 360); cr.scale(1 + 0.3 * lv, 1 + 0.3 * lv); cr.translate(-360, -360)
    mc = px(MOON_C)

    # 1. Moonrise (0.08-0.52): a point of light wakes on the rim and traces the crescent once; the moon fills in behind
    #    its feathered front, the trace line fading as the fill reaches it.
    trace = ease_in_out(phase(t, 0.08, 0.46))
    fillm = ease_in_out(phase(t, 0.16, 0.54))
    settle = phase(t, 0.5, 0.72)
    halo(cr, mc[0], mc[1], MOON_R * K * 1.9, (0.10 * fillm + 0.18 * bell(phase(t, 0.5, 1.0)) + 0.06 * settle) * fade)
    span = A_OUT1 - A_OUT0
    if trace > 0:
        cr.save(); cr.translate(OX, OX); cr.scale(K, K)
        if fillm > 0:
            src = grad(list(zip((0, .55, 1), MOON_COLORS)), 24, 84, 84, 24, 1.0)
            a_end = A_OUT0 - 30 + (span + 60) * fillm
            def wedge(a0, a1, alpha):
                if a1 <= a0 or alpha <= 0: return   # cairo would wrap a reversed arc into a full circle
                cr.save(); cr.move_to(*MOON_C)
                cr.arc(MOON_C[0], MOON_C[1], MOON_R * 1.6, math.radians(a0), math.radians(a1)); cr.close_path(); cr.clip()
                moon_path(cr); cr.set_source(src); cr.clip(); cr.paint_with_alpha(alpha); cr.restore()
            al = (0.6 + 0.4 * settle) * fade
            if fillm >= 1: wedge(A_OUT0 - 60, A_OUT1 + 60, al)
            else:
                FEATHER, STEPS = 46.0, 20
                wedge(A_OUT0 - 60, a_end - FEATHER, al)
                for k in range(STEPS):
                    b0 = a_end - FEATHER + FEATHER * k / STEPS
                    wedge(b0, b0 + FEATHER / STEPS + 0.3, al * (1 - (k + 0.5) / STEPS) ** 1.4)
        # The thin line of light: the outer rim drawn so far, fading once the fill has caught up.
        line_a = (1 - ease_out(phase(t, 0.44, 0.6))) * fade
        if line_a > 0:
            cr.set_line_cap(cairo.LINE_CAP_ROUND); cr.set_line_width(0.9)
            cr.set_source_rgba(*WARM, 0.85 * line_a)
            cr.arc(MOON_C[0], MOON_C[1], MOON_R, math.radians(A_OUT0), math.radians(A_OUT0 + span * trace)); cr.stroke()
        cr.restore()
        if 0 < trace < 1:   # the bright tip that draws it
            ang = math.radians(A_OUT0 + span * trace); r = MOON_R * K
            x, y = mc[0] + r * math.cos(ang), mc[1] + r * math.sin(ang)
            halo(cr, x, y, 26, 0.35 * fade); halo(cr, x, y, 9, 0.9 * fade, WARM)

    # 2. Play (0.5-0.78): the triangle glides in along its play axis inside the crescent and lands with a small overshoot.
    glide = phase(t, 0.5, 0.74)
    if glide > 0:
        dx = -9.0 * (1 - ease_out(glide))
        s = 0.82 + 0.18 * back_out(glide, 1.4)
        # 3. Press (0.8-0.92): it presses once like a button; one soft ring goes out.
        s *= 1 - 0.09 * bell(phase(t, 0.8, 0.92))
        cr.save(); cr.translate(OX, OX); cr.scale(K, K)
        cr.translate(PLAY_C[0] + dx, PLAY_C[1]); cr.scale(s, s); cr.translate(-PLAY_C[0], -PLAY_C[1])
        cr.move_to(*PLAY[0]); cr.line_to(*PLAY[1]); cr.line_to(*PLAY[2]); cr.close_path()
        cr.set_source(grad([(0, PLAY_COLORS[0]), (1, PLAY_COLORS[1])], 60, 34, 80, 58, ease_out(phase(glide, 0, 0.6)) * fade))
        cr.fill_preserve(); cr.set_line_width(5); cr.set_line_join(cairo.LINE_JOIN_ROUND); cr.stroke()
        cr.restore()
    ring = phase(t, 0.84, 1.0)
    if 0 < ring < 1:
        pc = px(PLAY_C); r = 60 + 200 * ease_out(ring)
        cr.set_line_width(1.5 + 3 * (1 - ring)); cr.set_source_rgba(*WARM, 0.32 * (1 - ring) ** 1.6 * fade)
        cr.arc(pc[0], pc[1], r, 0, 2 * math.pi); cr.stroke()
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
