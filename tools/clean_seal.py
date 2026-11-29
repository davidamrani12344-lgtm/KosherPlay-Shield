import sys, math
import numpy as np
from PIL import Image

def clean(src, dst, dark_thr=130):
    a = np.array(Image.open(src).convert('RGBA')).astype(np.float32)
    h, w = a.shape[:2]
    lum = a[..., :3].mean(axis=2)
    cx0, cy0 = w / 2, h / 2
    pts = []
    for deg in range(0, 360, 2):
        t = math.radians(deg)
        for r in range(int(min(w, h) * 0.47), int(min(w, h) * 0.38), -1):
            x = int(round(cx0 + r * math.cos(t))); y = int(round(cy0 + r * math.sin(t)))
            if a[y, x, 3] > 250 and lum[y, x] < dark_thr:
                pts.append((x, y)); break
    P = np.array(pts, dtype=np.float64)
    # least-squares circle fit, with one round of outlier rejection
    def fit(P):
        A = np.c_[2 * P[:, 0], 2 * P[:, 1], np.ones(len(P))]
        b = (P ** 2).sum(1)
        cx, cy, c = np.linalg.lstsq(A, b, rcond=None)[0]
        return cx, cy, math.sqrt(c + cx * cx + cy * cy)
    cx, cy, R = fit(P)
    d = np.hypot(P[:, 0] - cx, P[:, 1] - cy)
    keep = np.abs(d - R) < 2.5 * d.std() + 1
    cx, cy, R = fit(P[keep])
    yy, xx = np.mgrid[0:h, 0:w]
    dist = np.hypot(xx - cx, yy - cy)
    edge = R + 1.0                      # keep the dark border itself
    mask = np.clip(edge + 1.0 - dist, 0, 1)   # 1px anti-aliased edge
    a[..., 3] = a[..., 3] * mask
    Image.fromarray(a.clip(0, 255).astype(np.uint8), 'RGBA').save(dst, optimize=True)
    print(f"{src}: edge points {len(P)} (kept {keep.sum()}), center ({cx:.1f},{cy:.1f}) R={R:.1f}")

if __name__ == '__main__':
    clean(sys.argv[1], sys.argv[2])
