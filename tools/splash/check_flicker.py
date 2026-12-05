#!/usr/bin/env python3
"""
r35b item 8: measures the opening clip's moon-fill flicker (needs ffmpeg, numpy, Pillow).

A pixel of the finished mark "strobes" when its brightness goes up, down and up again (or the reverse) by more
than 5 levels in three frame steps: a flash, not a ripple gliding past. The fill (frames 20..85) must stay calm:
mean strobe under 0.5 % of the mark's pixels, no single frame over 3 %.

  python3 tools/splash/check_flicker.py [clip.mp4]     # default: app/src/main/res/raw/yumeiro_splash.mp4
"""
import os, subprocess, sys, tempfile
import numpy as np
from PIL import Image

MEAN_MAX, FRAME_MAX = 0.5, 3.0


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    clip = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "..", "..", "app", "src", "main", "res", "raw", "yumeiro_splash.mp4")
    tmp = tempfile.mkdtemp()
    subprocess.run(["ffmpeg", "-loglevel", "error", "-i", clip, "-start_number", "0", os.path.join(tmp, "f%03d.png")], check=True)
    names = sorted(os.listdir(tmp))
    frames = [np.asarray(Image.open(os.path.join(tmp, n)).convert("L"), dtype=np.float32) for n in names]
    mask = frames[120] > 40  # the finished mark, settled
    x = np.stack([f[mask] for f in frames])
    d = np.diff(x, axis=0)
    st = ((d[:-2] > 5) & (d[1:-1] < -5) & (d[2:] > 5)) | ((d[:-2] < -5) & (d[1:-1] > 5) & (d[2:] < -5))
    s = st.mean(axis=1)[20:85] * 100
    ok = s.mean() < MEAN_MAX and s.max() < FRAME_MAX
    print(f"{os.path.basename(clip)}: {len(frames)} frames, fill strobe mean {s.mean():.3f} % max {s.max():.2f} % -> {'PASS' if ok else 'FAIL'}")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
