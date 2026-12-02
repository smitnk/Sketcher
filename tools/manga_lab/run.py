"""MangaLineExtraction (MIT, ljsabc / Chengze Li) lab: export ONNX fp16 (dynamic H/W, x16), compare vs informative + anime2sketch.
The ONNX wrapper takes RGB 0..1 like every other Sketcher model, converts to gray *255 (the repo feeds raw 0..255 gray)
and divides the output by 255, so the app needs no 1-channel code path."""
import sys, os, time, json
sys.path.insert(0, "/tmp/MLE")
import numpy as np, torch, torch.nn as nn, onnxruntime as ort
from PIL import Image, ImageDraw
from model_torch import res_skip
IMGS = "app/src/debug/assets/testimages"; OUT = "out_manga"; os.makedirs(OUT, exist_ok=True)
S = 512; MULT = 16
res = {}

class Wrap(nn.Module):
    """RGB 0..1 -> gray 0..1 -> net. x255 / x(1/255) are folded into the first BN+shortcut and last conv (see fold()) so fp16 never sees 0..255."""
    def __init__(self, net, fold_scale):
        super().__init__(); self.net = net; self.k = 1.0 if fold_scale else 255.0
        self.register_buffer("w", torch.tensor([0.299, 0.587, 0.114]).view(1, 3, 1, 1))
    def forward(self, x):
        g = (x * self.w).sum(1, keepdim=True) * self.k
        return (self.net(g) * (1.0 if self.k == 1.0 else 1 / 255.0)).clamp(0.0, 1.0)  # 1 = white paper, 0 = line

def load():
    n = res_skip(); n.load_state_dict(torch.load("/tmp/MLE/erika.pth", map_location="cpu")); return n.eval()

def fold(n):
    with torch.no_grad():
        bn = n.block0.model[0].conv1.model[0]; bn.weight.mul_(255); bn.running_mean.div_(255)  # BN(255x) == BN'(x)
        n.block0.model[0].shortcut.model[0].weight.mul_(255)  # 1x1 shortcut conv also sees the raw input
        c = n.conv15.model[2]; c.weight.div_(255); c.bias.div_(255)
    return n

ref_net = load(); net = fold(load())
IMGS_L = sorted(f for f in os.listdir(IMGS) if f.endswith(".jpg"))
im0 = Image.open(f"{IMGS}/{IMGS_L[0]}").convert("RGB").resize((S, S), Image.BICUBIC)
x0 = torch.from_numpy(np.asarray(im0, np.float32).transpose(2, 0, 1)[None] / 255)
with torch.no_grad():
    y_ref = Wrap(ref_net, False).eval()(x0).numpy()
    y_fold = Wrap(net, True).eval()(x0).numpy()
res["fold_vs_ref_torch"] = {"max": float(np.abs(y_ref - y_fold).max()), "mean": float(np.abs(y_ref - y_fold).mean())}
res["torch_out_stats"] = {"min": float(y_ref.min()), "max": float(y_ref.max()), "mean": float(y_ref.mean())}
import onnx
from onnxconverter_common import float16
p32 = f"{OUT}/manga_lines_fp32.onnx"; p16 = f"{OUT}/manga_lines_fp16.onnx"
torch.onnx.export(Wrap(net, True).eval(), torch.zeros(1, 3, S, S), p32, input_names=["input"], output_names=["output"], opset_version=17, dynamo=False,
                  dynamic_axes={"input": {2: "h", 3: "w"}, "output": {2: "h", 3: "w"}})
onnx.save(float16.convert_float_to_float16(onnx.load(p32), keep_io_types=True), p16)
sess32 = ort.InferenceSession(p32); sess = ort.InferenceSession(p16)
res["manga"] = {"mb_fp16": os.path.getsize(p16) / 1e6, "mb_fp32": os.path.getsize(p32) / 1e6, "size_multiple": MULT}
y32 = sess32.run(None, {"input": x0.numpy()})[0]; y16 = sess.run(None, {"input": x0.numpy()})[0]
for k, v in {"onnx32_vs_torch": y32 - y_ref, "fp16_vs_torch": y16 - y_ref}.items():
    res["manga"][k] = {"max": float(np.abs(v).max()), "mean": float(np.abs(v).mean())}
y = sess.run(None, {"input": np.zeros((1, 3, 768, 512), np.float32)})[0]; res["manga"]["dyn_ok"] = list(y.shape)

def run(s, img, norm):
    x = np.asarray(img.convert("RGB").resize((S, S), Image.BICUBIC), np.float32) / 255
    if norm: x = x * 2 - 1
    n = s.get_inputs()[0].name
    t = time.time(); y = s.run(None, {n: x.transpose(2, 0, 1)[None]})[0][0, 0]; dt = time.time() - t
    if norm: y = (y + 1) / 2
    return Image.fromarray((y * 255).clip(0, 255).astype(np.uint8)), dt
inf = ort.InferenceSession("app/src/main/assets/models/lineart.onnx")
a2s = None
if os.path.exists("/tmp/a2s.onnx"): a2s = ort.InferenceSession("/tmp/a2s.onnx")
names = [f for f in sorted(os.listdir(IMGS)) if f.endswith(".jpg")]
cols = ["photo", "informative"] + (["anime2sketch"] if a2s else []) + ["manga_fp32", "manga"]
W = 300; sheet = Image.new("RGB", (W * len(cols), (W + 20) * len(names) + 24), "white")
d = ImageDraw.Draw(sheet)
for c, n in enumerate(cols): d.text((c * W + 6, 4), n, fill="black")
ms = []
for r, f in enumerate(names):
    im = Image.open(f"{IMGS}/{f}")
    outs = [im.convert("RGB"), run(inf, im, False)[0]]
    if a2s: outs.append(run(a2s, im, True)[0])
    outs.append(run(sess32, im, False)[0])
    o, dt = run(sess, im, False); outs.append(o); ms.append(round(dt * 1000))
    for c, o in enumerate(outs): sheet.paste(o.convert("RGB").resize((W, W)), (c * W, 24 + r * (W + 20)))
    d.text((6, 24 + r * (W + 20) + W + 2), f, fill="black")
res["manga"]["ms"] = ms
sheet.save(f"{OUT}/manga_sheet.jpg", quality=88)
json.dump(res, open(f"{OUT}/manga.json", "w"), indent=1); print(json.dumps(res))
