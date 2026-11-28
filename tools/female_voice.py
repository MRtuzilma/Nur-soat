"""
MMS (erkak) ovozini do'stona ayol ovoziga aylantiradi (WORLD vokoderi).
Ishlatish: python tools/female_voice.py <kirish_papka> <chiqish_papka> [f0_Hz] [formant] [jonlilik]
"""
import os, sys, subprocess, tempfile
import numpy as np, soundfile as sf, librosa, pyworld as pw

SRC, DST = sys.argv[1], sys.argv[2]
TARGET = float(sys.argv[3]) if len(sys.argv) > 3 else 215.0   # o'rtacha ovoz balandligi
FORMANT = float(sys.argv[4]) if len(sys.argv) > 4 else 1.17   # tembr (formantlar) siljishi
LIVELY = float(sys.argv[5]) if len(sys.argv) > 5 else 1.6     # ohang jonliligi
SR = 22050
os.makedirs(DST, exist_ok=True)

def warp_env(sp, a):
    """Spektral konvertni chastota bo'yicha a marta cho'zish (formantlarni ko'tarish)"""
    n = sp.shape[1]
    src = np.arange(n) / a
    out = np.empty_like(sp)
    for i in range(sp.shape[0]):
        out[i] = np.interp(src, np.arange(n), sp[i], right=sp[i, -1] * 0.05)
    return out

def convert(path_in, path_out):
    y, _ = librosa.load(path_in, sr=SR)
    x = y.astype(np.float64)
    f0, t = pw.harvest(x, SR, f0_floor=60, f0_ceil=400, frame_period=5.0)
    f0 = pw.stonemask(x, f0, t, SR)
    sp = pw.cheaptrick(x, f0, t, SR)
    ap = pw.d4c(x, f0, t, SR)
    v = f0 > 0
    if v.any():
        lf = np.log(f0[v]); mean = np.median(lf)
        # Jonli, do'stona ohang: tebranishni kuchaytirib, ayol balandligiga ko'chiramiz
        newlf = np.log(TARGET) + LIVELY * (lf - mean)
        # Gap oxirida ozgina ko'tarilish — mehribon, iliq ohang
        idx = np.where(v)[0]
        tail = idx[-max(1, len(idx) // 8):]
        bump = np.zeros(len(idx)); bump[-len(tail):] = np.linspace(0, 0.06, len(tail))
        f0n = f0.copy(); f0n[v] = np.exp(newlf + bump)
        f0n = np.clip(f0n, 0, 420)
    else:
        f0n = f0
    sp2 = warp_env(sp, FORMANT)
    yo = pw.synthesize(f0n, sp2, ap, SR, frame_period=5.0)
    yo = yo / max(1e-6, np.abs(yo).max()) * 0.9
    tmp = tempfile.mktemp(suffix=".wav")
    sf.write(tmp, yo.astype(np.float32), SR)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", tmp,
                    "-af", "highpass=f=90,lowpass=f=9500,acompressor=threshold=-20dB:ratio=2:attack=5:release=80,apad=pad_dur=0.12",
                    "-ar", "22050", "-ac", "1", "-c:a", "libvorbis", "-q:a", "5", path_out], check=True)
    os.remove(tmp)

files = sorted(f for f in os.listdir(SRC) if f.endswith(".ogg"))
only = os.environ.get("ONLY")
if only: files = [f for f in files if f in only.split(",")]
for f in files:
    convert(os.path.join(SRC, f), os.path.join(DST, f))
    print(f, flush=True)
