"""BT Ekran: ob-havo bo'laklarini Meta MMS o'zbek ovozi bilan yaratadi (Nur Soat bilan bir xil ovoz).
Model: facebook/mms-tts-uzb-script_cyrillic (CC-BY-NC 4.0).
Natija: ovoz/<kalit>.pcm — 16 bit, mono, 22050 Hz, jimligi kesilgan, balandligi tenglashtirilgan."""
import os, re, numpy as np, torch
from scipy.signal import resample_poly
from transformers import VitsModel, AutoTokenizer

MODEL = "facebook/mms-tts-uzb-script_cyrillic"
tok = AutoTokenizer.from_pretrained(MODEL)
model = VitsModel.from_pretrained(MODEL).eval()
vocab = tok.get_vocab()
SINGLE = dict(zip("abdfghijklmnopqrstuvxyz", "абдфгҳижклмнопқрстувхйз"))

def to_cyr(s):
    s = s.lower()
    for a in "‘’ʻʼ`": s = s.replace(a, "'")
    for a, b in (("o'", "ў"), ("g'", "ғ"), ("sh", "ш"), ("ch", "ч"),
                 ("yo", "ё"), ("yu", "ю"), ("ya", "я"), ("ye", "е")):
        s = s.replace(a, b)
    r = []
    for i, c in enumerate(s):
        prev = s[i - 1] if i > 0 else " "
        if c == "e":
            r.append("э" if (not prev.isalpha() or prev in "aeiouаэиоуўёюяе") else "е")
        elif c == "'":
            r.append("ъ")
        else:
            r.append(SINGLE.get(c, c))
    return "".join(r)

def prep(s):
    s = to_cyr(s).replace("-", " ")
    s = "".join(c if (c in vocab or c == " ") else ("" if c.isalnum() else " ") for c in s)
    return re.sub(r"\s+", " ", s).strip()

SR = model.config.sampling_rate
def say(text):
    parts = [p for p in re.split(r"(?<=[.!?,])\s+", text) if p.strip()]
    out = []
    for p in parts:
        torch.manual_seed(1)
        model.speaking_rate = 0.92
        model.noise_scale = 0.5
        with torch.no_grad():
            w = model(**tok(prep(p), return_tensors="pt")).waveform[0].numpy()
        out.append(w)
        out.append(np.zeros(int(SR * (0.18 if p.endswith(",") else 0.3)), dtype=np.float32))
    return np.concatenate(out[:-1])

def tidy(w):
    w = resample_poly(w, 441, 320).astype(np.float32)          # 16000 -> 22050
    fr = 220
    n = len(w) // fr
    rms = np.sqrt((w[:n * fr].reshape(n, fr) ** 2).mean(1))
    thr = max(rms.max() * 0.06, 1e-4)
    idx = np.where(rms >= thr)[0]
    b = max(0, idx[0] - 4) * fr
    e = min(n, idx[-1] + 9) * fr
    w = w[b:e]
    w = w / max(1e-6, float(np.abs(w).max())) * 0.89
    f = 220
    w[:f] *= np.linspace(0, 1, f); w[-f:] *= np.linspace(1, 0, f)
    return (w * 32767).astype("<i2")

os.makedirs("ovoz", exist_ok=True)
for line in open("katalog.tsv", encoding="utf-8"):
    k, t = line.rstrip("\n").split("\t")
    pcm = tidy(say(t))
    pcm.tofile(os.path.join("ovoz", k + ".pcm"))
    print("%-16s %.2fs  %s  ->  %s" % (k, len(pcm) / 22050, t, prep(t)), flush=True)

# Namuna: butun gap (tekshirish uchun)
import scipy.io.wavfile
nam = ["salom_tong", "bugun", "kun_8", "oy_12", "obhavo", "minus", "son_8", "gradus", "m_juda_sovuq", "o_qor", "oqyol"]
gap = []
for k in nam:
    gap.append(np.fromfile(os.path.join("ovoz", k + ".pcm"), dtype="<i2"))
    p = 0.26 if k in ("salom_tong", "oy_12", "gradus", "m_juda_sovuq", "o_qor") else 0.07
    gap.append(np.zeros(int(22050 * p), dtype="<i2"))
scipy.io.wavfile.write("namuna.wav", 22050, np.concatenate(gap))
print("Tayyor")
