"""
O'zbek ovoz yozuvlarini Microsoft Azure Speech (Madina ovozi) bilan yaratadi.
GitHub Secrets: AZURE_SPEECH_KEY, AZURE_SPEECH_REGION (masalan: westeurope),
AZURE_VOICE (ixtiyoriy, standart: uz-UZ-MadinaNeural).
Natija: app/src/main/assets/voice/*.mp3 va index.json (MP3 — barcha Android'larda ishlaydi)
"""
import json, os, sys, time, urllib.request, urllib.error
from xml.sax.saxutils import escape

sys.path.insert(0, os.path.dirname(__file__))
from phrases import out as PHRASES

KEY = os.environ["AZURE_SPEECH_KEY"].strip()
REGION = (os.environ.get("AZURE_SPEECH_REGION", "") or "westeurope").strip()
VOICE = (os.environ.get("AZURE_VOICE", "") or "uz-UZ-MadinaNeural").strip()
URL = "https://%s.tts.speech.microsoft.com/cognitiveservices/v1" % REGION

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
    """Rasmiy o'zbek lotin yozuvi: oʻ, gʻ va tutuq ʼ"""
    for a in "‘’ʼ`": s = s.replace(a, "'")
    s = s.replace("o'", "oʻ").replace("O'", "Oʻ").replace("g'", "gʻ").replace("G'", "Gʻ")
    return s.replace("'", "ʼ")

def synth(text):
    # Biroz sekinroq va iliqroq — bolalar uchun yoqimli
    ssml = ('<speak version="1.0" xml:lang="uz-UZ"><voice name="%s">'
            '<prosody rate="-8%%" pitch="+2%%">%s</prosody></voice></speak>') % (VOICE, escape(text))
    req = urllib.request.Request(URL, data=ssml.encode("utf-8"), method="POST")
    req.add_header("Ocp-Apim-Subscription-Key", KEY)
    req.add_header("Content-Type", "application/ssml+xml")
    req.add_header("X-Microsoft-OutputFormat", "audio-24khz-96kbitrate-mono-mp3")
    req.add_header("User-Agent", "NurSoat")
    return urllib.request.urlopen(req, timeout=60).read()

index, report = {}, []
for n, ph in enumerate(PHRASES, 1):
    for attempt in range(5):
        try:
            audio = synth(prep(ph))
            if len(audio) < 500: raise RuntimeError("bo'sh javob")
            break
        except urllib.error.HTTPError as e:
            print("Xato", e.code, e.read()[:300], flush=True)
            if e.code in (401, 403): sys.exit("Azure kalit yoki hudud (region) noto'g'ri")
            time.sleep(3 * (attempt + 1))
        except Exception as e:
            print("Xato:", e, flush=True); time.sleep(3 * (attempt + 1))
    else:
        sys.exit("Yozib bo'lmadi: " + ph)
    name = "v%03d.mp3" % n
    open(os.path.join(OUT, name), "wb").write(audio)
    index[key(ph)] = name
    report.append((name, ph))
    print(name, ph, flush=True)
    time.sleep(0.1)

json.dump(index, open(os.path.join(OUT, "index.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=0)
with open(os.path.join(OUT, "phrases.txt"), "w", encoding="utf-8") as f:
    f.write("# Azure: %s\n" % VOICE)
    for nm, ph in report: f.write("%s\t%s\n" % (nm, ph))
print("Tayyor:", len(index), "ta yozuv, ovoz:", VOICE)
