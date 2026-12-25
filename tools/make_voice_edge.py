"""
O'zbek ovoz yozuvlarini Madina ovozi (uz-UZ-MadinaNeural, edge-tts) bilan yaratadi.
Avto Launcher bilan aynan bir xil ovoz va sozlamalar (tezlik −8%).
Natija: app/src/main/assets/voice/*.ogg va index.json
"""
import asyncio, json, os, re, subprocess, sys, tempfile

sys.path.insert(0, os.path.dirname(__file__))
from phrases import out as PHRASES

VOICE = os.environ.get("VOICE", "") or "uz-UZ-MadinaNeural"
OUT = "app/src/main/assets/voice"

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

def speakable(s):
    # «Sovuq, issiq…» -> «Sovuq. Issiq…» — qisqa so'zdan keyin aniq to'xtam (launcher bilan bir xil)
    m = re.match(r"^(Juda sovuq|Sovuq|Salqin|Issiq), (.)(.*)$", s)
    if m: s = m.group(1) + ". " + m.group(2).upper() + m.group(3)
    for a in "‘’ʼ`": s = s.replace(a, "'")
    return s.replace("o'", "oʻ").replace("g'", "gʻ").replace("O'", "Oʻ").replace("G'", "Gʻ")

async def main():
    import edge_tts
    os.makedirs(OUT, exist_ok=True)
    for f in os.listdir(OUT): os.remove(os.path.join(OUT, f))
    tmp = tempfile.mkdtemp()
    index, report = {}, []
    for i, p in enumerate(PHRASES, 1):
        name = "v%03d.ogg" % i
        mp3 = os.path.join(tmp, "a.mp3")
        for attempt in range(6):
            try:
                await edge_tts.Communicate(speakable(p), VOICE, rate="-8%").save(mp3)
                if os.path.getsize(mp3) > 500: break
            except Exception as e:
                print("qayta:", p, e, file=sys.stderr, flush=True)
            await asyncio.sleep(3 * (attempt + 1))
        else:
            raise SystemExit("ovoz yaratilmadi: " + p)
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", mp3, "-ac", "1", "-ar", "24000",
                        "-af", "apad=pad_dur=0.1", "-c:a", "libvorbis", "-q:a", "4",
                        os.path.join(OUT, name)], check=True)
        index[key(p)] = name
        report.append((name, p))
        print(name, p, flush=True)
    # Og'iz yopish va og'iz ochish duolari: harakatli arabcha matnni arab ovozi o'qiydi
    U = open("app/src/main/java/uz/nursoat/Util.kt", encoding="utf-8").read()
    for n, var in (("dua1", "DUA_SAHAR"), ("dua2", "DUA_IFTOR")):
        ar = re.search(var + r' = arrayOf\(\s*"([^"]+)"', U).group(1)
        mp3 = os.path.join(tmp, "d.mp3")
        for attempt in range(6):
            try:
                await edge_tts.Communicate(ar, "ar-SA-HamedNeural", rate="-14%").save(mp3)
                if os.path.getsize(mp3) > 2000: break
            except Exception as e:
                print("qayta:", n, e, file=sys.stderr, flush=True)
            await asyncio.sleep(3 * (attempt + 1))
        else:
            raise SystemExit("duo ovozi yaratilmadi")
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", mp3, "-ac", "1", "-ar", "24000",
                        "-c:a", "libvorbis", "-q:a", "5", os.path.join(OUT, n + ".ogg")], check=True)
        index[n] = n + ".ogg"
        report.append((n + ".ogg", ar))
    json.dump(index, open(os.path.join(OUT, "index.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=0)
    with open(os.path.join(OUT, "phrases.txt"), "w", encoding="utf-8") as f:
        f.write("# Ovoz: %s (edge-tts, -8%%)\n" % VOICE)
        for n, p in report: f.write("%s\t%s\n" % (n, p))
    print("Tayyor:", len(index), "ta yozuv")

asyncio.run(main())
