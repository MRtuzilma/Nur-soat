"""Televizor shovqini fonida chaqiruv va buyruqlarni sinash (ilovadagi jonli natija usulining nusxasi)."""
import asyncio, json, re, subprocess, sys, wave
import edge_tts, vosk

src = open("app/src/main/java/uz/nursoat/Assistant.kt", encoding="utf-8").read()
WORDS = re.findall(r'"([^"]+)"', re.search(r"val WORDS = listOf\((.*?)\n        \)", src, re.S).group(1))

BG = ("Сегодня в столице прошла пресс-конференция, на которой обсуждались вопросы экономики и развития регионов. "
      "Эксперты отметили рост производства и увеличение экспорта. Погода в ближайшие дни будет переменчивой, ожидаются осадки.")
PHRASES = ["TV", "Tivi", "Hey TV", "Televizor", "Hey TV, kanalni oldinga o'tkaz", "Televizor, ovozni balandlat",
           "Hey TV, YouTubeni orqaga o'tkaz", "Ellik", "Bosh ekranga qayt"]

async def synth1(text, voice, path):
    await edge_tts.Communicate(text, voice).save(path)

def synth_retry(text, voice, path):
    import time
    for k in range(5):
        try:
            asyncio.run(synth1(text, voice, path)); return
        except Exception as e:
            print("qayta:", e.__class__.__name__); time.sleep(3)
    raise SystemExit("edge-tts ishlamadi")

def ff(*a):
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", *a], check=True)

synth_retry(BG, "ru-RU-DmitryNeural", "/tmp/bg.mp3")
ff("-i", "/tmp/bg.mp3", "-ar", "16000", "-ac", "1", "/tmp/bg.wav")
model = vosk.Model(sys.argv[1])

DIS = re.findall(r'"([^"]+)"', re.search(r"val DISTRACT = listOf\((.*?)\n        \)", src, re.S).group(1))

def run(wav, free=False, dis=False):
    if free:
        rec = vosk.KaldiRecognizer(model, 16000)
    else:
        rec = vosk.KaldiRecognizer(model, 16000, json.dumps(WORDS + (DIS if dis else [])))
    wf = wave.open(wav, "rb")
    out, last, change, start, n, t = [], "", 0, 0, 0, 0.0
    while True:
        d = wf.readframes(1600)
        if not d:
            break
        t += 0.1
        if rec.AcceptWaveform(d):
            tk = [("·" if x == "[unk]" else x) for x in json.loads(rec.Result()).get("text", "").split()]
            tk = tk if any(x != "·" for x in tk) else []
            if tk: out.append(("final", round(t, 1), tk))
            last, change, start = "", 0, 0
            continue
        n += 1
        if n % 2: continue
        tk = [x for x in json.loads(rec.PartialResult()).get("partial", "").split() if x != "[unk]"]
        k = " ".join(tk)
        if not k:
            last = ""; continue
        if k != last:
            last, change = k, t
            if not start: start = t
        elif t - change > 0.7 or t - start > 6:
            out.append(("jonli", round(t, 1), tk)); rec.Reset(); last, change, start = "", 0, 0
    return out

ff("-i", "/tmp/bg.wav", "-filter:a", "volume=0.32", "-ar", "16000", "-ac", "1", "/tmp/bgq.wav")
print("FON (faqat televizor): tor:", run("/tmp/bgq.wav"), " chalg'ituvchili:", run("/tmp/bgq.wav", dis=True))
for voice in ("uz-UZ-MadinaNeural", "uz-UZ-SardorNeural"):
    print("=====", voice)
    for i, p in enumerate(PHRASES):
        synth_retry(p, voice, f"/tmp/p{i}.mp3")
        ff("-i", f"/tmp/p{i}.mp3", "-ar", "16000", "-ac", "1", f"/tmp/p{i}.wav")
        # 1.5 s fon + buyruq + 3 s fon; fon -10 dB, uzluksiz
        ff("-i", "/tmp/bg.wav", "-i", f"/tmp/p{i}.wav", "-filter_complex",
           "[0]volume=0.32,atrim=0:9[b];[1]adelay=1500,apad=pad_dur=3[v];[b][v]amix=inputs=2:duration=shortest:normalize=0",
           "-ar", "16000", "-ac", "1", f"/tmp/m{i}.wav")
        print(f"{p!r:38} -> SHOVQIN {run(f'/tmp/m{i}.wav', dis=True)}")
        print(f"{'':38}    TOZA    {run(f'/tmp/p{i}.wav', dis=True)}")
