package uz.nursoat

/** Bitta ob-havo foni (assets/decor/havo.html dagi sahna) */
class Scene(val key: String, val cat: String, val emoji: String, val name: String, val desc: String) {
    val label: String get() = emoji + " " + name
}

/** Ob-havo fonlari ro'yxati va ob-havoga qarab tanlash */
object Scenes {
    val all = listOf(
        Scene("qor1", "qor", "\u2744\uFE0F", "Qor 1", "yirik momiq qor"),
        Scene("qor2", "qor", "\u2744\uFE0F", "Qor 2", "katta qor parchalari"),
        Scene("qor3", "qor", "\u2744\uFE0F", "Qor 3", "archalar va uycha"),
        Scene("yomgir1", "yomgir", "\uD83C\uDF27", "Yomg'ir 1", "oynadagi tomchilar"),
        Scene("yomgir2", "yomgir", "\uD83C\uDF27", "Yomg'ir 2", "kuchli yomg'ir va chaqmoq"),
        Scene("yomgir3", "yomgir", "\uD83C\uDF27", "Yomg'ir 3", "ko'lmakdagi halqalar"),
        Scene("shamol1", "shamol", "\uD83D\uDCA8", "Shamol 1", "uchayotgan barglar"),
        Scene("shamol2", "shamol", "\uD83D\uDCA8", "Shamol 2", "egilayotgan daraxtlar"),
        Scene("muz1", "muz", "\uD83E\uDDCA", "Muz 1", "shiferdagi sumalaklar"),
        Scene("muz2", "muz", "\uD83E\uDDCA", "Muz 2", "oynadagi qirov"),
        Scene("quyosh1", "quyosh", "\u2600\uFE0F", "Quyosh 1", "kuydiruvchi quyosh"),
        Scene("quyosh2", "quyosh", "\u2600\uFE0F", "Quyosh 2", "yorilgan yer va ulkan quyosh")
    )

    /** Tur -> qachon chiqishi */
    val cats = linkedMapOf(
        "qor" to "Qor yog'sa",
        "yomgir" to "Yomg'ir yog'sa",
        "shamol" to "Kuchli shamol (10 m/s dan)",
        "muz" to "Sovuq (\u221210° va past)",
        "quyosh" to "Jazirama (+35° va yuqori)"
    )

    fun of(cat: String): List<Scene> = all.filter { it.cat == cat }
    fun byKey(k: String): Scene? = all.firstOrNull { it.key == k }
    fun chosen(p: Prefs, cat: String): Scene = byKey(p.scene(cat)) ?: of(cat)[0]

    /** Faqat harf va raqamlar */
    fun plain(t: String): String = t.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }

    /** Matndagi nom bo'yicha: "❄️ Qor 1", "yomgir 2" ... */
    fun find(text: String): Scene? {
        val s = plain(text)
        return all.firstOrNull { s.contains(it.key) }
    }

    /** Hozirgi ob-havoga mos fon turi (yo'q bo'lsa — bo'sh) */
    fun catFor(w: WeatherData): String {
        val c = w.code
        return when {
            c in 71..77 || c == 85 || c == 86 -> "qor"
            c in 51..67 || c in 80..82 || c >= 95 -> "yomgir"
            w.temp <= -10 -> "muz"
            w.wind >= 10.0 -> "shamol"
            w.temp >= 35 && w.isDay && c <= 3 -> "quyosh"
            else -> ""
        }
    }
}
