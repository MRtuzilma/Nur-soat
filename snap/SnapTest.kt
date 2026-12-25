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

    @Test fun land() = shot("w640dp-h360dp-land-xhdpi", 1280, 720, true, "land")
    @Test fun port() = shot("w360dp-h640dp-port-xhdpi", 720, 1280, true, "port")
    @Test fun pair() = shot("w640dp-h360dp-land-xhdpi", 1280, 720, false, "pair")
}
