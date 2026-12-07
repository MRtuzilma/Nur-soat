"""Ovozli yordamchini sinash: edge-tts bilan buyruqlar yaratiladi, Vosk grammatikasi bilan taniladi."""
import asyncio, json, re, subprocess, sys, wave
import edge_tts, vosk

src = open("app/src/main/java/uz/nursoat/Assistant.kt", encoding="utf-8").read()
block = re.search(r"val WORDS = listOf\((.*?)\n        \)", src, re.S).group(1)
WORDS = re.findall(r'"([^"]+)"', block)

PHRASES = [
    "Tivi", "Televizor", "Kanalni oldinga o'tkaz", "Kanalni orqaga o'tkaz", "Keyingi kanal",
    "YouTubeni oldinga o'tkaz", "YouTubeni orqaga o'tkaz", "Yutubni och", "Ovozni balandlat",
    "Ovozni kamaytir", "Ovozni pasaytir", "Ellik", "Qirqqa", "Qirq besh", "Yigirma beshga",
    "Bosh ekranga qayt", "Uyga qayt", "Televizorni ko'rsat", "Tivi kanalni oldinga o'tkaz",
    "Bugun havo juda yaxshi ekan", "Men bozorga boraman", "Madina qayerda",
]

async def synth(text, voice, path):
    await edge_tts.Communicate(text, voice).save(path)

if len(sys.argv) > 2:
    PHRASES = [x.strip() for x in open(sys.argv[2], encoding="utf-8") if x.strip()]
model = vosk.Model(sys.argv[1])
for voice in ("uz-UZ-MadinaNeural", "uz-UZ-SardorNeural"):
    print("=====", voice)
    for i, p in enumerate(PHRASES):
        mp3 = f"/tmp/t{i}.mp3"; wav = f"/tmp/t{i}.wav"
        asyncio.run(synth(p, voice, mp3))
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", mp3, "-ar", "16000", "-ac", "1", wav], check=True)
        rec = vosk.KaldiRecognizer(model, 16000, json.dumps(WORDS))
        rec.SetWords(True)
        wf = wave.open(wav, "rb")
        out = []
        while True:
            d = wf.readframes(1600)
            if not d:
                break
            if rec.AcceptWaveform(d):
                out.append(json.loads(rec.Result()))
        out.append(json.loads(rec.FinalResult()))
        words = [(w["word"], round(w["conf"], 2)) for o in out for w in o.get("result", [])]
        print(f"{p!r:40} -> {words}")
