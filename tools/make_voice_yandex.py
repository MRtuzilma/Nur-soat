"""
O'zbek ovoz yozuvlarini Yandex SpeechKit (Yulduz ovozi) bilan yaratadi.
GitHub Secrets: YANDEX_API_KEY (majburiy), YANDEX_FOLDER_ID (ixtiyoriy),
YANDEX_VOICE (ixtiyoriy, standart: yulduz), YANDEX_ROLE (ixtiyoriy, standart: friendly).
Natija: app/src/main/assets/voice/*.ogg va index.json
"""
import base64, json, os, sys, time, urllib.request, urllib.error

sys.path.insert(0, os.path.dirname(__file__))
from phrases import out as PHRASES

KEY = os.environ["YANDEX_API_KEY"].strip()
FOLDER = os.environ.get("YANDEX_FOLDER_ID", "").strip()
VOICE = os.environ.get("YANDEX_VOICE", "").strip() or "yulduz"
ROLE = os.environ.get("YANDEX_ROLE", "").strip() or "friendly"
URL = "https://tts.api.cloud.yandex.net/tts/v3/utteranceSynthesis"

OUT = "app/src/main/assets/voice"
os.makedirs(OUT, exist_ok=True)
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

def prep(s):
    """Rasmiy o'zbek lotin yozuvi: oʻ, gʻ va tutuq belgisi ʼ"""
    for a in "‘’ʼ`": s = s.replace(a, "'")
    s = s.replace("o'", "oʻ").replace("O'", "Oʻ").replace("g'", "gʻ").replace("G'", "Gʻ")
    return s.replace("'", "ʼ")

def synth(text, role):
    hints = [{"voice": VOICE}]
    if role: hints.append({"role": role})
    body = {
        "text": text,
        "hints": hints,
        "outputAudioSpec": {"containerAudio": {"containerAudioType": "OGG_OPUS"}},
        "loudnessNormalizationType": "LUFS",
    }
    req = urllib.request.Request(URL, data=json.dumps(body).encode("utf-8"), method="POST")
    req.add_header("Authorization", "Api-Key " + KEY)
    req.add_header("Content-Type", "application/json")
    if FOLDER: req.add_header("x-folder-id", FOLDER)
    raw = urllib.request.urlopen(req, timeout=60).read().decode("utf-8")
    audio = b""
    # Javob — bir nechta JSON qatorlar (oqim)
    dec = json.JSONDecoder(); i = 0; raw = raw.strip()
    while i < len(raw):
        obj, j = dec.raw_decode(raw, i)
        res = obj.get("result", obj)
        chunk = res.get("audioChunk", {}).get("data")
        if chunk: audio += base64.b64decode(chunk)
        i = j
        while i < len(raw) and raw[i] in " \r\n\t": i += 1
    if not audio: raise RuntimeError("Bo'sh javob: " + raw[:300])
    return audio

role = ROLE
index, report = {}, []
for n, ph in enumerate(PHRASES, 1):
    for attempt in range(4):
        try:
            audio = synth(prep(ph), role)
            break
        except urllib.error.HTTPError as e:
            msg = e.read().decode("utf-8", "ignore")[:400]
            print("Xato", e.code, msg, flush=True)
            if e.code in (400,) and role and "role" in msg.lower():
                print("Bu ovozda", role, "ohangi yo'q — ohangsiz davom etamiz", flush=True)
                role = ""
                continue
            if e.code in (401, 403): sys.exit("API kalit noto'g'ri yoki ruxsat yo'q")
            time.sleep(3 * (attempt + 1))
        except Exception as e:
            print("Xato:", e, flush=True); time.sleep(3 * (attempt + 1))
    else:
        sys.exit("Yozib bo'lmadi: " + ph)
    name = "v%03d.ogg" % n
    open(os.path.join(OUT, name), "wb").write(audio)
    index[key(ph)] = name
    report.append((name, ph))
    print(name, ph, flush=True)
    time.sleep(0.15)

json.dump(index, open(os.path.join(OUT, "index.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=0)
with open(os.path.join(OUT, "phrases.txt"), "w", encoding="utf-8") as f:
    f.write("# Yandex SpeechKit: %s (%s)\n" % (VOICE, role or "-"))
    for nm, ph in report: f.write("%s\t%s\n" % (nm, ph))
print("Tayyor:", len(index), "ta yozuv, ovoz:", VOICE, role)
