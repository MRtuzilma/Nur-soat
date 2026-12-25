package uz.nursoat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class SnapTest {
    private fun shot(q: String, w: Int, h: Int, on: Boolean, name: String) {
        RuntimeEnvironment.setQualifiers(q)
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        Tv.connected = on
        Tv.tvName = "YASIN 2K Android TV"
        Tv.volLevel = 24
        val p = PultPanel(a, 0xFF5FE0D0.toInt()) { }
        a.setContentView(p)
        for (i in 0..2) {
            shadowOf(Looper.getMainLooper()).idle()
            p.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            p.layout(0, 0, w, h)
        }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        p.draw(Canvas(b))
        val f = File(System.getProperty("snap.out")!!, "$name.png")
        FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun dua(q: String, w: Int, h: Int, kind: Int, name: String) {
        RuntimeEnvironment.setQualifiers(q)
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = DuaView(a)
        v.setBackgroundColor(0xFF07122A.toInt())
        v.set(kind, if (kind == 1) "06:21" else "17:58")
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        FileOutputStream(File(System.getProperty("snap.out")!!, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun dua1() = dua("w960dp-h600dp-land-hdpi", 1280, 800, 1, "dua1")
    @Test fun dua2() = dua("w960dp-h600dp-land-hdpi", 1280, 800, 2, "dua2")
    @Test fun dua3() = dua("w360dp-h640dp-port-xhdpi", 720, 1280, 2, "dua3")
    @Test fun land() = shot("w640dp-h360dp-land-xhdpi", 1280, 720, true, "land")
    @Test fun port() = shot("w360dp-h640dp-port-xhdpi", 720, 1280, true, "port")
    @Test fun pair() = shot("w640dp-h360dp-land-xhdpi", 1280, 720, false, "pair")
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SceneTest {
    private fun w(t: Int, wind: Double, code: Int, day: Boolean) =
        WeatherData(t, t, 50, wind, code, day, t, t, 360, 1080, emptyList(), 0L, "")

    @Test fun nomlar() {
        for (s in Scenes.all) {
            org.junit.Assert.assertEquals(s.key, Scenes.plain(s.label))
            org.junit.Assert.assertEquals(s, Scenes.find("\uD83D\uDCCC Har doim tursin: " + s.name))
            org.junit.Assert.assertEquals(s, Scenes.find("\u2705 Ob-havoga qarab shu chiqsin: " + s.name))
        }
        for (k in Decor.names.keys) {
            org.junit.Assert.assertEquals(k, Decor.byLabel(Decor.label(k)))
            org.junit.Assert.assertEquals(k, Decor.byLabel("\uD83D\uDCCC Har doim tursin: " + Decor.names[k]))
        }
        org.junit.Assert.assertNull(Decor.byLabel("\uD83C\uDF19 Ramazon"))
        org.junit.Assert.assertNull(Scenes.find("\uD83D\uDCCA Holat"))
    }

    @Test fun havo() {
        org.junit.Assert.assertEquals("qor", Scenes.catFor(w(-12, 2.0, 73, true)))
        org.junit.Assert.assertEquals("yomgir", Scenes.catFor(w(8, 12.0, 63, true)))
        org.junit.Assert.assertEquals("muz", Scenes.catFor(w(-10, 2.0, 0, false)))
        org.junit.Assert.assertEquals("shamol", Scenes.catFor(w(15, 11.0, 2, true)))
        org.junit.Assert.assertEquals("quyosh", Scenes.catFor(w(38, 3.0, 0, true)))
        org.junit.Assert.assertEquals("", Scenes.catFor(w(38, 3.0, 0, false)))
        org.junit.Assert.assertEquals("", Scenes.catFor(w(20, 3.0, 1, true)))
    }
}
