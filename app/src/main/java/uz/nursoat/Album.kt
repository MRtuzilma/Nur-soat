package uz.nursoat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File

/** Telegram orqali yuborilgan oila suratlari (slayd-shou uchun) */
object Album {
    const val MAX = 80

    fun dir(ctx: Context): File {
        val d = File(ctx.filesDir, "albom")
        d.mkdirs()
        return d
    }

    fun list(ctx: Context): List<File> =
        (dir(ctx).listFiles() ?: emptyArray()).filter { it.name.endsWith(".jpg") }.sortedBy { it.name }

    fun count(ctx: Context): Int = list(ctx).size

    fun clear(ctx: Context) {
        for (f in dir(ctx).listFiles() ?: emptyArray()) f.delete()
        State.albumVersion++
    }

    /** Yuklab olingan rasmni kichraytirib albomga qo'shish (fon oqimida chaqiriladi) */
    fun add(ctx: Context, src: File): Boolean {
        return try {
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            BitmapFactory.decodeFile(src.absolutePath, o)
            if (o.outWidth <= 0) return false
            var ss = 1
            while (o.outWidth / (ss * 2) >= 1600 || o.outHeight / (ss * 2) >= 1600) ss *= 2
            val o2 = BitmapFactory.Options()
            o2.inSampleSize = ss
            var bm = BitmapFactory.decodeFile(src.absolutePath, o2) ?: return false
            val rot = try {
                when (ExifInterface(src.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                    6 -> 90f
                    3 -> 180f
                    8 -> 270f
                    else -> 0f
                }
            } catch (e: Exception) { 0f }
            if (rot != 0f) {
                val m = Matrix()
                m.postRotate(rot)
                val r = Bitmap.createBitmap(bm, 0, 0, bm.width, bm.height, m, true)
                if (r != bm) bm.recycle()
                bm = r
            }
            val out = File(dir(ctx), "s" + System.currentTimeMillis() + ".jpg")
            out.outputStream().use { bm.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            bm.recycle()
            val all = list(ctx)
            if (all.size > MAX) {
                for (f in all.take(all.size - MAX)) f.delete()
            }
            State.albumVersion++
            true
        } catch (e: Throwable) {
            false
        }
    }

    /** Ekranga moslab o'qish */
    fun load(f: File, maxW: Int, maxH: Int): Bitmap? {
        return try {
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            BitmapFactory.decodeFile(f.absolutePath, o)
            var ss = 1
            while (o.outWidth / (ss * 2) >= maxW && o.outHeight / (ss * 2) >= maxH) ss *= 2
            val o2 = BitmapFactory.Options()
            o2.inSampleSize = ss
            BitmapFactory.decodeFile(f.absolutePath, o2)
        } catch (e: Throwable) {
            null
        }
    }
}
