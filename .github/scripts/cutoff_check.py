#!/usr/bin/env python3
"""Engine-cutoff detector (numpy + PIL).  python3 cutoff_check.py <cutoff_dir> [--images <testimages_dir>] | --selftest

Per run (<dir>/debug/<label>/): ink = final_render pixels that differ from the paper colour; subject = subject_mask.png.
Edge coverage = fraction of subject-mask boundary pixels within a dilated-ink neighbourhood (~2% of subject size).
Verdicts: CUTOFF (overall < 0.6, a significant outer band < 0.35, or >=2 significant 6x6 cells < 0.15),
CLIPPED (subject touches a frame side whose original image border is plain backdrop), ENGINE_FALLBACK
(requested engine != crop.txt lineSource), NO_MASK (no backdrop found -> nothing to compare), NO_DUMP.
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


def side_bg_fraction(rgb):
    """Per side: fraction of border pixels close to the overall border median colour (plain backdrop)."""
    pc = paper_colour(rgb)
    d = lambda v: (np.abs(v.astype(np.int32) - pc).max(axis=-1) <= 40).mean()
    return {"left": d(rgb[:, 0]), "right": d(rgb[:, -1]), "top": d(rgb[0]), "bottom": d(rgb[-1])}


def analyse(final, mask, source, original=None):
    """final/source/original: HxWx3 uint8; mask: HxW bool. Returns dict of metrics (no verdict mixing with engine info)."""
    h, w = mask.shape
    res = {"cov": None, "worst_band": None, "worst_band_name": "", "bad_cells": 0, "clipped": [], "verdict": []}
    if mask.mean() > 0.999 or mask.sum() < 50:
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
    # crop clipping: subject touches a frame side that is plain backdrop in the original image
    ref = original if original is not None else source
    bgf = side_bg_fraction(ref)
    touch = {"left": mask[:, 0].mean(), "right": mask[:, -1].mean(), "top": mask[0].mean(), "bottom": mask[-1].mean()}
    for s in touch:
        if touch[s] > 0.015 and bgf[s] > 0.9:
            res["clipped"].append(s)
    if res["clipped"]:
        res["verdict"].append("CLIPPED")
    return res, edge & ~near  # uncovered edge pixels


def parse_crop(path):
    d = {}
    if os.path.exists(path):
        t = open(path, errors="ignore").read()
        m = re.search(r"lineSource=(\S+)", t); d["lineSource"] = m.group(1) if m else ""
        m = re.search(r"genMs=(\d+)", t); d["genMs"] = m.group(1) if m else ""
    return d


def find_original(images, name):
    if not images:
        return None
    for ext in ("jpg", "jpeg", "png", "webp"):
        p = os.path.join(images, f"{name}.{ext}")
        if os.path.exists(p):
            return load(p, "RGB")
    return None


def tile(rgb, th):
    im = Image.fromarray(rgb)
    return im.resize((max(1, int(im.width * th / im.height)), th))


def run_dir(root, images):
    meta = {}
    mp = os.path.join(root, "meta.tsv")
    if os.path.exists(mp):
        for row in csv.DictReader(open(mp), delimiter="\t"):
            meta[row["label"]] = row
    labels = sorted(meta) if meta else sorted(os.listdir(os.path.join(root, "debug")))
    rows, tiles, TH = [], [], 260
    for lab in labels:
        m = meta.get(lab, {})
        img = m.get("img") or lab.split("_")[0]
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
        res, unc = analyse(final, mask, src, find_original(images, img))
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
    # clipping: figure touches the left frame side while the original image had plain backdrop there
    cm = mask.copy(); cm[:, :60] = cm[:, 60:61]              # arm continues to the frame edge
    clip, _ = analyse(render(cm & ~erode4(cm)), cm, src, original=paper)
    print(f"clipped  : clipped_sides={clip['clipped']} verdict={clip['verdict']}")
    ok &= "CLIPPED" in clip["verdict"]
    # end-to-end via run_dir on a temp tree
    tmp = tempfile.mkdtemp()
    for lab, ink in (("selftest_flow", cut_ink), ("selftest_ai", outline)):
        d = os.path.join(tmp, "debug", lab); os.makedirs(d)
        Image.fromarray(render(ink)).save(os.path.join(d, "final_render.png"))
        Image.fromarray((mask * 255).astype(np.uint8)).save(os.path.join(d, "subject_mask.png"))
        Image.fromarray(src).save(os.path.join(d, "source.png"))
        open(os.path.join(d, "crop.txt"), "w").write("lineSource=CLASSIC\ngenMs=123\n")
    with open(os.path.join(tmp, "meta.tsv"), "w") as f:
        f.write("label\timg\tengine\nselftest_flow\tx\tflow\nselftest_ai\tx\tai\n")
    rows = run_dir(tmp, None)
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
    imgs = a[a.index("--images") + 1] if "--images" in a else None
    run_dir(a[0], imgs)
