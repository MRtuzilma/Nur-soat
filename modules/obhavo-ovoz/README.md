# ObHavoOvoz — ob-havoni o'zbekcha ovozda aytish moduli

Nur Soat ilovasidan olingan mustaqil qism. Boshqa Android ilovaga (masalan Avto Launcher) qo'shish uchun.

## Nima qiladi
Open-Meteo'dan (bepul, kalitsiz) hozirgi ob-havoni oladi va oldindan yozib olingan o'zbekcha ovoz bilan aytadi:

> «Soat o'n ikki bo'ldi. Havo olti daraja. Sovuq, issiq kiyinishni unutmang. Qor yog'ish ehtimoli bor. Yo'lda ehtiyot bo'ling.»

Faqat bitta ovoz ishlatiladi — telefonning TTS ovoziga o'tmaydi.

## Qo'shish (dasturchi / Claude uchun)
1. `ObHavoOvoz.kt` ni loyihaga ko'chiring, birinchi qatordagi `package uz.obhavo` ni loyiha paketiga o'zgartiring
   (yoki shundayligicha `app/src/main/java/uz/obhavo/` ga qo'ying).
2. Ovoz yozuvlarini ko'chiring: Nur-soat reposidagi **`app/src/main/assets/voice/`** papkasining hammasi
   (`index.json` va `v*.ogg`/`v*.mp3`) → loyihaning `app/src/main/assets/voice/` papkasiga.
   Bu papka har doim eng yangi ovozda (keyinchalik Madina ovoziga o'tsa ham shu yerdan olinadi).
3. `AndroidManifest.xml` da: `<uses-permission android:name="android.permission.INTERNET" />`
4. Chaqirish:
   ```kotlin
   // Faqat ob-havo:
   ObHavoOvoz.aytish(context, lat = 41.5506, lon = 60.6317)
   // Soat bilan birga:
   ObHavoOvoz.aytish(context, 41.5506, 60.6317, soatBilan = true)
   // Ekranda ham ko'rsatish uchun natijani olish:
   ObHavoOvoz.aytish(context, lat, lon) { w ->
       if (w != null) textView.text = "${w.harorat}°C, " + ObHavoOvoz.tavsif(w.kod)
   }
   ```
   Har soatda aytish uchun mavjud taymer/servisdan `minute == 0` bo'lganda chaqirish kifoya.

## Muhim
- Gaplar matni ovoz yozuvlari bilan **aynan bir xil** bo'lishi kerak (`index.json` kalitlari).
  Matnni o'zgartirsangiz, yozuvi topilmagan gap aytilmaydi. Yangi gap kerak bo'lsa —
  Nur-soat reposidagi `tools/phrases.py` ga qo'shilib, ovozlar qayta yaratiladi.
- Harorat −40…+50 °C oralig'ida yozib olingan.
- Kompilyatsiya Nur-soat reposidagi GitHub Actions'da tekshiriladi.
