"""
O'zbek ovoz yozuvlarini yaratadi (GitHub Actions'da ishlaydi).
Model: facebook/mms-tts-uzb-script_cyrillic (Meta MMS, CC-BY-NC 4.0).
Natija: app/src/main/assets/voice/*.ogg va index.json
"""
import json, os, re, subprocess, sys, unicodedata
import numpy as np, torch, scipy.io.wavfile
from transformers import VitsModel, AutoTokenizer

sys.path.insert(0, os.path.dirname(__file__))
from phrases import out as PHRASES

OUT = "app/src/main/assets/voice"
TMP = "/tmp/voice_wav"
os.makedirs(OUT, exist_ok=True); os.makedirs(TMP, exist_ok=True)
for f in os.listdir(OUT): os.remove(os.path.join(OUT, f))

def key(s):
    s = s.lower()
    for a in "‘’ʻʼ`": s = s.replace(a, "'")
    r, sp = [], False
    for c in s:
        if c.isalnum() or c in "'-":
            if sp and r: r.append(" ")
            r.append(c); sp = False
        else:
            sp = True
    return "".join(r)

MODEL = "facebook/mms-tts-uzb-script_cyrillic"
tok = AutoTokenizer.from_pretrained(MODEL)
model = VitsModel.from_pretrained(MODEL).eval()
vocab = tok.get_vocab()
print("Lug'at:", "".join(sorted(k for k in vocab if len(k) == 1)))

VOW = set("aeiou")
SINGLE = dict(zip("abdfghijklmnopqrstuvxyz", "абдфгҳижклмнопқрстувхйз"))

def to_cyr(s):
    """O'zbek lotin -> o'zbek kirill (MMS modeli kirillcha o'qiydi)"""
    s = s.lower()
    for a in "\u2018\u2019\u02bb\u02bc`": s = s.replace(a, "'")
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

for t in ["To'qqiz", "Yo'l ehtiyot", "Ma'lumoti yog'moqda", "Quyoshli, ellik yetti", "Yengil kiyining"]:
    print(t, "->", to_cyr(t), "->", prep(t))

rate = model.config.sampling_rate
index, report = {}, []
for i, ph in enumerate(PHRASES, 1):
    # Gaplarni alohida aytib, orasiga qisqa pauza qo'yamiz — tabiiyroq chiqadi
    parts = [p for p in re.split(r"(?<=[.!?])\s+", ph) if p.strip()]
    audio = []
    for p in parts:
        t = prep(p)
        torch.manual_seed(1)
        inp = tok(t, return_tensors="pt")
        with torch.no_grad():
            model.speaking_rate = 0.9
            model.noise_scale = 0.5
            wav = model(**inp).waveform[0].numpy()
        audio.append(wav)
        audio.append(np.zeros(int(rate * 0.35), dtype=np.float32))
    wav = np.concatenate(audio[:-1]) if audio else np.zeros(1, dtype=np.float32)
    wav = wav / max(1e-6, float(np.abs(wav).max())) * 0.9
    name = "v%03d.ogg" % i
    wpath = os.path.join(TMP, "v%03d.wav" % i)
    scipy.io.wavfile.write(wpath, rate, (wav * 32767).astype(np.int16))
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wpath,
                    "-af", "apad=pad_dur=0.15,highpass=f=70",
                    "-ar", "22050", "-ac", "1", "-c:a", "libvorbis", "-q:a", "5",
                    os.path.join(OUT, name)], check=True)
    index[key(ph)] = name
    report.append((name, ph, len(wav) / rate))
    print("%s  %.1fs  %s" % (name, len(wav) / rate, ph), flush=True)

json.dump(index, open(os.path.join(OUT, "index.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=0)
with open(os.path.join(OUT, "phrases.txt"), "w", encoding="utf-8") as f:
    for n, ph, d in report: f.write("%s\t%.2f\t%s\n" % (n, d, ph))
print("Tayyor:", len(index), "ta yozuv")
