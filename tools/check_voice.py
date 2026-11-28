"""Yaratilgan ovozlarni Whisper bilan qayta matnga aylantirib, tushunarliligini tekshiradi."""
import os, sys
from transformers import pipeline
d = "app/src/main/assets/voice"
asr = pipeline("automatic-speech-recognition", model="openai/whisper-small", device="cpu")
lines = open(os.path.join(d, "phrases.txt"), encoding="utf-8").read().splitlines()
sel = [l for i, l in enumerate(lines) if i < 26 or "harorati" not in l or i % 10 == 0]
for l in sel:
    n, dur, ph = l.split("\t")
    r = asr(os.path.join("/tmp/voice_wav", n.replace(".ogg", ".wav")),
            generate_kwargs={"language": "uzbek", "task": "transcribe"})
    print("%s | %s\n      -> %s" % (n, ph, r["text"].strip()), flush=True)
