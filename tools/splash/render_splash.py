#!/usr/bin/env python3
# Yumeiro — Copyright (C) 2026 siamform
# Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
"""
r34 K (v3, "Yume no shizuku", a dream's drop): renders Yumeiro's opening (app/src/main/res/raw/yumeiro_splash.mp4).

  The drop: one bead of warm light falls into the still night and touches it where the play button will be.
  Ripples: thin rings spread like ink on still water. On the dark they are a whisper; where they cross the crescent
           they are gold, and the moon is painted in behind them. The ring grain then melts into the logo's gradient.
  The echo: one ripple runs back in to the drop's point, and the play button condenses there from a bright bead.
  Sheen: one sweep of moonlight runs along the rim. It ends on the exact still logo, then leaves (drifts forward and
         dissolves), as before. Design notes: yumeiro-docs, session r34 round 4, SPLASH_K.md.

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


# ---- r34 K (v3, "Yume no shizuku", a dream's drop) ----
# The drop falls where the play button will be, its ripples paint the crescent like ink spreading on still water,
# and the last ripple runs back in and becomes the play button. One rim sheen, then the exact still logo.
DROP_AT = PLAY_C                      # where the drop lands (mark units)
# r35b item 8: four soft ripples ~8 frames apart (was seven thin rings 2 frames apart: every pixel of the crescent
# strobed at ~30 Hz while it filled, the owner's "moon filling flickers").
RING_BIRTHS = [0.20 + 0.07 * k for k in range(4)]
FEATHER = 9.0                         # mark units: the fill's soft leading edge (was a hard clip)
RING_SPEED = 150.0                    # mark units per unit of t
REVEAL_FROM, REVEAL_TO = 0.20, 0.56   # the crescent fills in behind the ripple front
SOLID_FROM, SOLID_TO = 0.42, 0.66     # the ripple grain melts into the logo's own gradient
ECHO_FROM, ECHO_TO = 0.56, 0.70       # one ripple runs back in to the drop's point
PLAY_FROM, PLAY_TO = 0.66, 0.82       # the play button condenses where it met
SHEEN_FROM, SHEEN_TO = 0.80, 0.97     # one sweep of moonlight along the rim


def ring_path(cr, c, r, wob, seed):
    """A ripple: a circle with a soft marbled wobble that calms as it grows."""
    n = 96
    for k in range(n + 1):
        a = 2 * math.pi * k / n
        rr = r * (1 + wob * (0.6 * math.sin(3 * a + seed) + 0.4 * math.sin(5 * a - 1.7 * seed)))
        x, y = c[0] + rr * math.cos(a), c[1] + rr * math.sin(a)
        (cr.move_to if k == 0 else cr.line_to)(x, y)
    cr.close_path()


def soft_ring(cr, c, r, w, rgb, a):
    """r35b item 8: a ripple as a soft band (no hard, aliasing edge that shimmers as it moves)."""
    if a <= 0.004 or r <= 0: return
    g = cairo.RadialGradient(c[0], c[1], max(0.0, r - w), c[0], c[1], r + w)
    g.add_color_stop_rgba(0, *rgb, 0); g.add_color_stop_rgba(0.5, *rgb, a); g.add_color_stop_rgba(1, *rgb, 0)
    cr.set_source(g); cr.arc(c[0], c[1], r + w, 0, 2 * math.pi); cr.fill()


def draw(cr, t, leave=0.0):
    cr.set_source_rgb(0, 0, 0); cr.paint()
    lv = ease_out(leave); fade = 1 - ease_out(phase(leave, 0, 0.7))
    cr.save(); cr.translate(360, 360); cr.scale(1 + 0.3 * lv, 1 + 0.3 * lv); cr.translate(-360, -360)
    mc = px(MOON_C); dp = px(DROP_AT)

    # 1. The drop (0.02-0.20): a bead of warm light falls into the dark, quickening, with a short tail.
    fall = phase(t, 0.02, 0.20)
    if 0 < fall < 1:
        y = dp[1] - 300 * (1 - fall ** 2)
        tail = 46 * fall
        g = cairo.LinearGradient(dp[0], y - tail, dp[0], y)
        g.add_color_stop_rgba(0, *WARM, 0); g.add_color_stop_rgba(1, *WARM, 0.55)
        cr.set_source(g); cr.set_line_width(3.2); cr.set_line_cap(cairo.LINE_CAP_ROUND)
        cr.move_to(dp[0], y - tail); cr.line_to(dp[0], y); cr.stroke()
        halo(cr, dp[0], y, 22, 0.45); halo(cr, dp[0], y, 7, 0.95, WARM)
    # The touch: a short flash where it lands.
    touch = phase(t, 0.19, 0.30)
    if 0 < touch < 1: halo(cr, dp[0], dp[1], 40 + 30 * touch, 0.7 * (1 - touch) ** 1.5, WARM)

    # Moonlight behind the mark grows with the fill.
    fill_r = ease_out(phase(t, REVEAL_FROM, REVEAL_TO))
    settle = phase(t, 0.6, 0.8)
    halo(cr, mc[0], mc[1], MOON_R * K * 1.9, (0.10 * fill_r + 0.16 * bell(phase(t, 0.55, 1.0)) + 0.06 * settle) * fade)

    cr.save(); cr.translate(OX, OX); cr.scale(K, K)
    src = grad(list(zip((0, .55, 1), MOON_COLORS)), 24, 84, 84, 24, 1.0)
    # 2. Ripples (0.20-0.62): thin rings leave the drop. On the "water" they are a whisper; inside the crescent they
    #    are gold and leave the moon painted behind them.
    front = RING_SPEED * max(0.0, t - RING_BIRTHS[0])
    solid = ease_in_out(phase(t, SOLID_FROM, SOLID_TO))
    if t > REVEAL_FROM:
        # The crescent fills up to the ripple front, its leading edge feathered so no pixel switches on in one frame;
        # every pixel only ever brightens until the logo is solid (r35b item 8).
        cr.save(); moon_path(cr); cr.clip()
        reach = max(front * 0.92, 0.01)
        m = cairo.RadialGradient(DROP_AT[0], DROP_AT[1], max(0.0, reach - FEATHER), DROP_AT[0], DROP_AT[1], reach + 0.01)
        m.add_color_stop_rgba(0, 0, 0, 0, (0.28 + 0.72 * solid) * fade); m.add_color_stop_rgba(1, 0, 0, 0, 0)
        cr.set_source(src); cr.mask(m)
        cr.restore()
    for k, born in enumerate(RING_BIRTHS):
        age = t - born
        if age <= 0: continue
        r = RING_SPEED * age
        life = clamp(1 - r / 120.0) * ease_out(phase(age, 0, 0.03))
        if life <= 0: continue
        a_water = 0.16 * life ** 1.5 * (1 - 0.5 * k / len(RING_BIRTHS)) * fade
        soft_ring(cr, DROP_AT, r, 1.6, GOLD, a_water)
        a_moon = 0.5 * life * (1 - solid) * fade
        if a_moon > 0.004:
            cr.save(); moon_path(cr); cr.clip()
            soft_ring(cr, DROP_AT, r, 2.4, WARM, a_moon); cr.restore()

    # 3. The echo (0.56-0.70): one ripple runs back in from the rim to the drop's point.
    echo = phase(t, ECHO_FROM, ECHO_TO)
    if 0 < echo < 1:
        r = 34 * (1 - ease_in_out(echo)) + 1.5
        ring_path(cr, DROP_AT, r, 0.02 * (1 - echo), 2.1)
        cr.set_source_rgba(*WARM, 0.5 * bell(echo) * fade); cr.set_line_width(1.0 + 0.8 * echo); cr.stroke()

    # 4. Play (0.66-0.82): the button condenses where the echo met, from a bright bead to the triangle, and settles.
    form = phase(t, PLAY_FROM, PLAY_TO)
    if form > 0:
        s = 0.25 + 0.75 * back_out(form, 1.5)
        cr.save(); cr.translate(PLAY_C[0], PLAY_C[1]); cr.scale(s, s); cr.translate(-PLAY_C[0], -PLAY_C[1])
        cr.move_to(*PLAY[0]); cr.line_to(*PLAY[1]); cr.line_to(*PLAY[2]); cr.close_path()
        cr.set_source(grad([(0, PLAY_COLORS[0]), (1, PLAY_COLORS[1])], 60, 34, 80, 58, ease_out(phase(form, 0, 0.5)) * fade))
        cr.fill_preserve(); cr.set_line_width(5); cr.set_line_join(cairo.LINE_JOIN_ROUND); cr.stroke()
        cr.restore()
        bead = 1 - phase(form, 0, 0.45)
        if bead > 0: cr.restore(); halo(cr, dp[0], dp[1], 18, 0.9 * bead * fade, WARM); cr.save(); cr.translate(OX, OX); cr.scale(K, K)

    # 5. Sheen (0.80-0.97): one sweep of moonlight runs along the outer rim and fades; the logo is then exactly still.
    sh = phase(t, SHEEN_FROM, SHEEN_TO)
    if 0 < sh < 1:
        span = A_OUT1 - A_OUT0
        head = A_OUT0 + span * ease_in_out(sh)
        cr.save(); moon_path(cr); cr.clip()
        for k in range(10):
            a0 = head - 4.0 * (k + 1)
            cr.arc(MOON_C[0], MOON_C[1], MOON_R - 1.2, math.radians(a0), math.radians(a0 + 4.2))
            cr.set_source_rgba(*WARM, 0.5 * bell(sh) * (1 - k / 10) * fade); cr.set_line_width(2.4); cr.stroke()
        cr.restore()
    cr.restore()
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
                    "-crf", "22", "-tune", "animation", "-preset", "veryslow", "-g", "600", "-keyint_min", "600", "-sc_threshold", "0", "-movflags", "+faststart", "-an",
                    "-metadata", "title=Yumeiro opening", os.path.abspath(out)], check=True)
    if keep:
        os.makedirs(keep, exist_ok=True)
        for f in os.listdir(tmp): shutil.copy(os.path.join(tmp, f), keep)
    shutil.rmtree(tmp)
    print(os.path.abspath(out), os.path.getsize(out), "bytes,", n_anim + n_leave + 1, "frames")


if __name__ == "__main__":
    main()
