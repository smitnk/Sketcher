#!/usr/bin/env python3
"""Engine-cutoff detector (numpy + PIL).  python3 cutoff_check.py <cutoff_dir> [--images <ignored>] | --selftest

Per run (<dir>/debug/<label>/): ink = final_render pixels that differ from the paper colour; subject = subject_mask.png.
Edge coverage = fraction of subject-mask boundary pixels within a dilated-ink neighbourhood (~2% of subject size).
Verdicts: CUTOFF (overall < 0.6, a significant outer band < 0.35, or >=2 significant 6x6 cells < 0.15),
CLIPPED (a side that crop.txt's crop box cut through, where the subject mask still has foreground on that
side of the drawing, ignoring blobs < 0.3% of the image), ENGINE_FALLBACK (requested engine != crop.txt lineSource),
NO_MASK (mask unreliable: > 55% foreground or > 25 blobs > 0.05% area, or no usable backdrop -> not judged),
NO_DUMP.
"""
import os, re, sys, csv, tempfile, shutil
import numpy as np
from PIL import Image, ImageDraw

OVERALL_MIN, BAND_MIN, CELL_MIN = 0.6, 0.35, 0.15
EXPECT = {"ai": "AI", "cartoon": "CARTOON", "classic": "CLASSIC", "fast": "FAST_EDGES", "flow": "FLOW_LINES"}


def box_any(a, r):
    """Square dilation of a bool array by radius r via integral image."""
    if r <= 0:
        return a.copy()
    h, w = a.shape
    p = np.pad(a.astype(np.int32), r)
    c = np.zeros((p.shape[0] + 1, p.shape[1] + 1), np.int64)
    c[1:, 1:] = p.cumsum(0).cumsum(1)
    k = 2 * r + 1
    s = c[k:k + h, k:k + w] - c[:h, k:k + w] - c[k:k + h, :w] + c[:h, :w]
    return s > 0


def erode4(a):
    p = np.pad(a, 1, constant_values=True)  # frame border is not an "edge"
    return a & p[:-2, 1:-1] & p[2:, 1:-1] & p[1:-1, :-2] & p[1:-1, 2:]


def load(path, mode):
    return np.array(Image.open(path).convert(mode))


def paper_colour(rgb):
    b = np.concatenate([rgb[0], rgb[-1], rgb[:, 0], rgb[:, -1]])
    return np.median(b, axis=0)


def blob_filter(a, min_px):
    """Sizes of 4-connected foreground blobs, and a copy of `a` without blobs smaller than min_px.
    Row runs are found with numpy, then merged with a small union-find (no scipy needed)."""
    runs, rows = [], {}
    for y in range(a.shape[0]):
        d = np.diff(np.concatenate([[0], a[y].astype(np.int8), [0]]))
        for s, e in zip(np.flatnonzero(d == 1), np.flatnonzero(d == -1)):
            rows.setdefault(y, []).append(len(runs))
            runs.append((y, int(s), int(e)))
    parent = list(range(len(runs)))

    def find(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    for y in range(1, a.shape[0]):
        for i in rows.get(y, []):
            _, s, e = runs[i]
            for j in rows.get(y - 1, []):
                _, s2, e2 = runs[j]
                if s < e2 and s2 < e:  # overlapping in x on adjacent rows -> same blob
                    parent[find(i)] = find(j)
    root = [find(i) for i in range(len(runs))]
    size = {}
    for i, (y, s, e) in enumerate(runs):
        size[root[i]] = size.get(root[i], 0) + (e - s)
    keep = np.zeros(a.shape, bool)
    for i, (y, s, e) in enumerate(runs):
        if size[root[i]] >= min_px:
            keep[y, s:e] = True
    return list(size.values()), keep


def unreliable(mask):
    """Busy backgrounds (e.g. grass) give masks we should not judge."""
    h, w = mask.shape
    if mask.mean() > 0.55:
        return True
    sizes, _ = blob_filter(mask, 0)
    return sum(s > 0.0005 * h * w for s in sizes) > 25


def clipped_sides(mask, crop):
    """crop = (x0, y0, x1, y1, W, H) from crop.txt, W x H being the full source. A side is clipped only when
    the crop box cut that side off (x0>0, x1<W, y0>0, y1<H) and the cleaned mask still has subject on that drawing edge."""
    if crop is None:
        return []
    x0, y0, x1, y1, W, H = crop
    h, w = mask.shape
    _, clean = blob_filter(mask, 0.003 * h * w)
    cut = {"left": x0 > 0, "right": x1 < W, "top": y0 > 0, "bottom": y1 < H}
    edge = {"left": clean[:, 0], "right": clean[:, -1], "top": clean[0], "bottom": clean[-1]}
    return [s for s in ("left", "right", "top", "bottom") if cut[s] and edge[s].mean() > 0.01]


def analyse(final, mask, source, crop=None):
    """final/source: HxWx3 uint8; mask: HxW bool; crop: crop.txt box tuple or None.
    Returns dict of metrics (no verdict mixing with engine info)."""
    h, w = mask.shape
    res = {"cov": None, "worst_band": None, "worst_band_name": "", "bad_cells": 0, "clipped": [], "verdict": []}
    if mask.mean() > 0.999 or mask.sum() < 50 or unreliable(mask):
        res["verdict"].append("NO_MASK")
        return res, None
    ys, xs = np.where(mask)
    x0, x1, y0, y1 = xs.min(), xs.max() + 1, ys.min(), ys.max() + 1
    bw, bh = x1 - x0, y1 - y0
    ink = np.abs(final.astype(np.int32) - paper_colour(final)).max(axis=-1) > 40
    r = max(2, int(round(0.02 * max(bw, bh))))
    near = box_any(ink, r)
    edge = mask & ~erode4(mask)
    n_edge = int(edge.sum())
    if n_edge < 20:
        res["verdict"].append("NO_MASK")
        return res, None
    covered = edge & near
    res["cov"] = float(covered.sum() / n_edge)
    # outer bands (12% of bbox) and 6x6 grid
    bx, by = max(1, int(0.12 * bw)), max(1, int(0.12 * bh))
    yy, xx = np.mgrid[0:h, 0:w]
    bands = {"left": (xx < x0 + bx), "right": (xx >= x1 - bx), "top": (yy < y0 + by), "bottom": (yy >= y1 - by)}
    sig_band = max(20, int(0.04 * n_edge))
    worst, wname = 1.0, ""
    for name, sel in bands.items():
        e = edge & sel
        n = int(e.sum())
        if n >= sig_band:
            c = float((e & near).sum() / n)
            if c < worst:
                worst, wname = c, name
    res["worst_band"], res["worst_band_name"] = (worst if wname else None), wname
    sig_cell = max(15, int(0.015 * n_edge))
    gx = np.clip(((xx - x0) * 6 // max(1, bw)), 0, 5)
    gy = np.clip(((yy - y0) * 6 // max(1, bh)), 0, 5)
    bad = []
    for j in range(6):
        for i in range(6):
            e = edge & (gx == i) & (gy == j)
            n = int(e.sum())
            if n >= sig_cell and (e & near).sum() / n < CELL_MIN:
                bad.append((i, j))
    res["bad_cells"] = len(bad)
    if res["cov"] < OVERALL_MIN or (wname and worst < BAND_MIN) or len(bad) >= 2:
        res["verdict"].append("CUTOFF")
    # crop clipping: the crop box cut a side through the subject
    res["clipped"] = clipped_sides(mask, crop)
    if res["clipped"]:
        res["verdict"].append("CLIPPED")
    return res, edge & ~near  # uncovered edge pixels


def parse_crop(path):
    d = {"crop": None}
    if os.path.exists(path):
        t = open(path, errors="ignore").read()
        m = re.search(r"lineSource=(\S+)", t); d["lineSource"] = m.group(1) if m else ""
        m = re.search(r"genMs=(\d+)", t); d["genMs"] = m.group(1) if m else ""
        m = re.search(r"crop: x0=(\d+) y0=(\d+) x1=(\d+) y1=(\d+) of (\d+)x(\d+)", t)
        d["crop"] = tuple(int(v) for v in m.groups()) if m else None
    return d


def tile(rgb, th):
    im = Image.fromarray(rgb)
    return im.resize((max(1, int(im.width * th / im.height)), th))


def run_dir(root):
    meta = {}
    mp = os.path.join(root, "meta.tsv")
    if os.path.exists(mp):
        for row in csv.DictReader(open(mp), delimiter="\t"):
            meta[row["label"]] = row
    labels = sorted(meta) if meta else sorted(os.listdir(os.path.join(root, "debug")))
    rows, tiles, TH = [], [], 260
    for lab in labels:
        m = meta.get(lab, {})
        eng = m.get("engine") or (lab.split("_")[1] if "_" in lab else "?")
        d = os.path.join(root, "debug", lab)
        crop = parse_crop(os.path.join(d, "crop.txt"))
        need = ["final_render.png", "subject_mask.png", "source.png"]
        row = {"label": lab, "req": eng, "actual": crop.get("lineSource", "?"), "genMs": crop.get("genMs", "?"),
               "cov": "-", "band": "-", "verdict": ""}
        if not all(os.path.exists(os.path.join(d, n)) for n in need):
            row["verdict"] = "NO_DUMP" + ("" if m.get("gen_seen", "1") == "1" else " (no GEN_DONE)")
            rows.append(row); continue
        final = load(os.path.join(d, need[0]), "RGB")
        mask = load(os.path.join(d, need[1]), "L") > 127
        src = load(os.path.join(d, need[2]), "RGB")
        res, unc = analyse(final, mask, src, crop["crop"])
        v = list(res["verdict"])
        if eng in EXPECT and crop.get("lineSource") and crop["lineSource"] != EXPECT[eng]:
            v.append("ENGINE_FALLBACK")
        if res["cov"] is not None:
            row["cov"] = f"{res['cov']:.2f}"
        if res["worst_band"] is not None:
            row["band"] = f"{res['worst_band']:.2f} ({res['worst_band_name']})"
        row["cells"] = res["bad_cells"]
        row["verdict"] = " ".join(v) if v else "OK"
        if res["clipped"]:
            row["verdict"] += " [" + ",".join(res["clipped"]) + "]"
        rows.append(row)
        # contact-sheet cell: source | final with red overlay on uncovered subject edges
        ov = final.copy()
        if unc is not None:
            ov[box_any(unc, 1)] = (255, 0, 0)
        a, b = tile(src, TH), tile(ov, TH)
        cell = Image.new("RGB", (a.width + b.width + 4, TH + 16), (40, 40, 40))
        cell.paste(a, (0, 16)); cell.paste(b, (a.width + 4, 16))
        ImageDraw.Draw(cell).text((2, 2), f"{lab} {row['cov']} {row['verdict'][:28]}", fill=(255, 255, 0))
        tiles.append(cell)
    # REPORT.md
    lines = ["# Engine cutoff report", "",
             "| label | engine req / actual | genMs | coverage | worst band | bad cells | verdict |", "|---|---|---|---|---|---|---|"]
    for r in rows:
        lines.append(f"| {r['label']} | {r['req']} / {r['actual']} | {r['genMs']} | {r['cov']} | {r['band']} | {r.get('cells','-')} | {r['verdict']} |")
    flagged = [r for r in rows if r["verdict"] not in ("OK",) and not r["verdict"].startswith("NO_MASK")]
    lines += ["", f"{len(rows)} runs, {len(flagged)} flagged (CUTOFF/CLIPPED/ENGINE_FALLBACK/NO_DUMP)."]
    open(os.path.join(root, "REPORT.md"), "w").write("\n".join(lines) + "\n")
    if tiles:
        cols = 3
        cw = max(t.width for t in tiles)
        rh = TH + 16
        nrows = (len(tiles) + cols - 1) // cols
        sheet = Image.new("RGB", (cols * (cw + 6), nrows * (rh + 6)), (0, 0, 0))
        for i, t in enumerate(tiles):
            sheet.paste(t, ((i % cols) * (cw + 6), (i // cols) * (rh + 6)))
        sheet.save(os.path.join(root, "sheet.jpg"), quality=80)
    print("\n".join(lines))
    return rows


def figure_mask(h=400, w=400):
    m = np.zeros((h, w), bool)
    yy, xx = np.mgrid[0:h, 0:w]
    m |= (xx - 200) ** 2 + (yy - 70) ** 2 < 35 ** 2          # head
    m[105:260, 170:230] = True                                # torso
    m[115:150, 40:360] = True                                 # T-pose arms
    m[260:370, 170:195] = True; m[260:370, 205:230] = True    # legs
    return m


def selftest():
    mask = figure_mask()
    outline = mask & ~erode4(mask)
    paper = np.full((400, 400, 3), 255, np.uint8)
    src = paper.copy(); src[mask] = (150, 150, 150)
    def render(ink):
        f = paper.copy(); f[box_any(ink, 1)] = 0; return f
    ok = True
    full, _ = analyse(render(outline), mask, src)
    cut_ink = outline.copy(); cut_ink[:, :110] = False       # left arm + hand missing
    cut, unc = analyse(render(cut_ink), mask, src)
    print(f"full ink : cov={full['cov']:.2f} verdict={full['verdict']}")
    print(f"left arm missing: cov={cut['cov']:.2f} band={cut['worst_band']:.2f}({cut['worst_band_name']}) cells={cut['bad_cells']} verdict={cut['verdict']} uncovered_px={int(unc.sum())}")
    ok &= full["verdict"] == [] and cut["verdict"] == ["CUTOFF"]

    # CLIPPED, left: arm runs to the left edge and the crop box cut 60 px off the original left side
    cm = mask.copy(); cm[:, :60] = cm[:, 60:61]
    clip, _ = analyse(render(cm & ~erode4(cm)), cm, src, (60, 0, 400, 400, 400, 400))
    print(f"clipped  : clipped_sides={clip['clipped']} verdict={clip['verdict']}")
    ok &= clip["clipped"] == ["left"] and "CLIPPED" in clip["verdict"]

    # not CLIPPED: feet reach the bottom row but the crop box is not cut at the bottom (y1 == H)
    feet = mask.copy(); feet[360:, 170:230] = True
    nb, _ = analyse(render(feet & ~erode4(feet)), feet, src, (0, 0, 400, 400, 400, 400))
    print(f"feet, uncut bottom: clipped_sides={nb['clipped']} verdict={nb['verdict']}")
    ok &= nb["clipped"] == [] and nb["verdict"] == []

    # CLIPPED, bottom: same feet, but the crop box was cut 30 px above the original bottom
    cb, _ = analyse(render(feet & ~erode4(feet)), feet, src, (0, 0, 400, 370, 400, 400))
    print(f"feet, cut bottom  : clipped_sides={cb['clipped']} verdict={cb['verdict']}")
    ok &= cb["clipped"] == ["bottom"]

    # not CLIPPED: a speck on the cut left edge is below 0.3% of the image area and is ignored
    speck = mask.copy(); speck[10:14, 0:4] = True
    sp, _ = analyse(render(speck & ~erode4(speck)), speck, src, (60, 0, 400, 400, 400, 400))
    print(f"speck on cut side : clipped_sides={sp['clipped']} verdict={sp['verdict']}")
    ok &= sp["clipped"] == [] and "CLIPPED" not in sp["verdict"]

    # NO_MASK: busy background covering > 55% of the image
    busy = np.zeros_like(mask); busy[:, :240] = True
    bz, _ = analyse(render(busy & ~erode4(busy)), busy, src)
    print(f"busy background  : verdict={bz['verdict']}")
    ok &= bz["verdict"] == ["NO_MASK"]

    # NO_MASK: 30 separate blobs of 100 px (> 0.05% of 160000 px) -> unreliable
    many = np.zeros_like(mask)
    for k in range(30):
        many[10 + 75 * (k // 6):20 + 75 * (k // 6), 10 + 65 * (k % 6):20 + 65 * (k % 6)] = True
    mn, _ = analyse(render(many & ~erode4(many)), many, src)
    print(f"30 blobs         : verdict={mn['verdict']}")
    ok &= mn["verdict"] == ["NO_MASK"]

    # end-to-end via run_dir on a temp tree
    tmp = tempfile.mkdtemp()
    for lab, ink in (("selftest_flow", cut_ink), ("selftest_ai", outline)):
        d = os.path.join(tmp, "debug", lab); os.makedirs(d)
        Image.fromarray(render(ink)).save(os.path.join(d, "final_render.png"))
        Image.fromarray((mask * 255).astype(np.uint8)).save(os.path.join(d, "subject_mask.png"))
        Image.fromarray(src).save(os.path.join(d, "source.png"))
        open(os.path.join(d, "crop.txt"), "w").write("crop: x0=0 y0=0 x1=400 y1=400 of 400x400\nlineSource=CLASSIC\ngenMs=123\n")
    with open(os.path.join(tmp, "meta.tsv"), "w") as f:
        f.write("label\timg\tengine\nselftest_flow\tx\tflow\nselftest_ai\tx\tai\n")
    rows = run_dir(tmp)
    rv = {r["label"]: r["verdict"] for r in rows}
    ok &= "CUTOFF" in rv["selftest_flow"] and "ENGINE_FALLBACK" in rv["selftest_flow"] and "CUTOFF" not in rv["selftest_ai"] and os.path.exists(os.path.join(tmp, "sheet.jpg"))
    shutil.rmtree(tmp)
    print("SELFTEST", "PASS" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    a = sys.argv[1:]
    if "--selftest" in a:
        sys.exit(selftest())
    if not a:
        sys.exit(__doc__)
    run_dir(a[0])  # --images <dir> is still accepted by the workflow but no longer needed
