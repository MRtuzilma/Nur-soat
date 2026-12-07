"""Ilova ovozda aytadigan barcha gaplar ro'yxatini Kotlin kodidan chiqaradi."""
import re, sys
src = "app/src/main/java/uz/nursoat/"
W = open(src + "Weather.kt", encoding="utf-8").read()
U = open(src + "Util.kt", encoding="utf-8").read()
C = open(src + "ClockService.kt", encoding="utf-8").read()

ones = ["nol","bir","ikki","uch","to'rt","besh","olti","yetti","sakkiz","to'qqiz"]
tens = ["","o'n","yigirma","o'ttiz","qirq","ellik","oltmish","yetmish","sakson","to'qson"]
def num(n):
    if n < 0: return "minus " + num(-n)
    if n < 10: return ones[n]
    if n < 100:
        t, o = tens[n // 10], n % 10
        return t if o == 0 else t + " " + ones[o]
    return str(n)

out = []
def add(s):
    if s not in out: out.append(s)

# Soatlar
hp = re.search(r'fun hourPhrase.*?\n(.*?)\n    }', U, re.S).group(1)
special = dict((int(a), b) for a, b in re.findall(r'(\d+) -> "([^"]+)"', hp))
for h in range(24):
    add(special.get(h, "Soat " + num(h) + " bo'ldi."))
for name in ("VALUE_TIME", "BED_TEXT"):
    add(re.search(name + r' = "([^"]+)"', U).group(1))
# Harorat
for t in range(-40, 51):
    add("Havo " + num(t) + " daraja.")
# Ob-havo tavsifi
desc = re.search(r'fun desc\(.*?\n(.*?)\n    }', W, re.S).group(1)
for s in re.findall(r'"([^"]+)"', desc):
    add(s + ".")
# Tavsiyalar
adv = re.search(r'fun adviceList\(.*?\n(.*?)\n    }', W, re.S).group(1)
for s in re.findall(r'"([^"]+)"', adv):
    add(s)
# Kundalik: tong, zaryadlovchi, namoz
for name in ("MORNING", "CHARGER_OFF", "CHARGER_ON"):
    add(re.search(name + r' = "([^"]+)"', U).group(1))
pr = re.search(r'PRAYER_TEXT = arrayOf\((.*?)\)', U, re.S).group(1)
for s_ in re.findall(r'"([^"]+)"', pr):
    add(s_)
# Eslatmalar, Ramazon, bayramlar
rm = re.search(r'REMINDERS = arrayOf\((.*?)\n    \)', U, re.S).group(1)
for s_ in re.findall(r'"([^"]+)"', rm):
    add(s_)
for name in ("SAHAR_10", "SAHAR_END", "IFTOR", "BIRTHDAY"):
    add(re.search(name + r' = "([^"]+)"', U).group(1))
hol = re.search(r'HOLIDAYS = arrayOf\((.*?)\n    \)', U, re.S).group(1)
for s_ in re.findall(r'"[gh]:[0-9-]+\|([^"]+)"', hol):
    add(s_)
# Ertangi ob-havo
td = re.search(r'TOMORROW_DAY = "([^"]+)"', U).group(1)
tn = re.search(r'TOMORROW_NIGHT = "([^"]+)"', U).group(1)
for t in range(-40, 51):
    add(td + " " + num(t) + " daraja.")
for t in range(-40, 51):
    add(tn + " " + num(t) + " daraja.")
tm = re.search(r'fun tomorrowList\(.*?\n(.*?)\n    }', W, re.S).group(1)
for s_ in re.findall(r'"([^"]+)"', tm):
    add(s_)

# Juma, yulduzchalar
for name in ("JUMA", "ARAFA", "QADR", "STAR_ADD", "STAR_DEL", "STAR_ZERO", "STAR_TIE", "STAR_SAD",
             "WEEK_WIN", "WEEK_WIN2", "WEEK_CONG", "WEEK_CONG2", "WEEK_OTHERS", "WEEK_NEW"):
    add(re.search(name + r' = "([^"]+)"', U).group(1))
for name in ("STAR_FIRST", "STAR_PRAISE"):
    for s_ in re.findall(r'"([^"]+)"', re.search(name + r' = arrayOf\((.*?)\n    \)', U, re.S).group(1)):
        add(s_)
ca = re.search(r'STAR_COUNT_A = "([^"]*)"', U).group(1); cb = re.search(r'STAR_COUNT_B = "([^"]*)"', U).group(1)
for n in range(1, 101):
    add(ca + num(n) + cb)
na = re.search(r'STAR_NEED_A = "([^"]*)"', U).group(1); nb = re.search(r'STAR_NEED_B = "([^"]*)"', U).group(1)
for n in range(1, 31):
    add(na + num(n) + nb)
for s_ in re.findall(r'"([^"]+)"', re.search(r'val NAMES = arrayOf\((.*?)\n    \)', U, re.S).group(1)):
    add(s_ + "!")

# Ovozli yordamchi
for name in ("LABBAY", "XOP", "NOT_UNDERSTOOD", "TV_OFF", "VOL_UP_Q", "VOL_DOWN_Q"):
    add(re.search(name + r' = "([^"]+)"', U).group(1))
va = re.search(r'VOL_A = "([^"]*)"', U).group(1)
vu = re.search(r'VOL_UP_B = "([^"]*)"', U).group(1)
vd = re.search(r'VOL_DOWN_B = "([^"]*)"', U).group(1)
for n in range(0, 101):
    add(va + num(n) + vu)
    add(va + num(n) + vd)

# Xizmat xabarlari
for s in re.findall(r'listOf\("([^"]+)"\)', C):
    add(s)

if __name__ == "__main__":
    for s in out: print(s)
    print(len(out), "ta gap", file=sys.stderr)
