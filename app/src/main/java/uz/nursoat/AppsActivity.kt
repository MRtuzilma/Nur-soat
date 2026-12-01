package uz.nursoat

import android.app.Activity
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/**
 * Launcher uchun «Ilovalar» ro'yxati — telefondagi barcha ilovalarni ochish.
 * 1 daqiqa hech narsa bosilmasa, o'zi yopilib, soat qaytadi.
 */
class AppsActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private val idle = Runnable { finish() }
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun dp(v: Int): Int = Util.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Neu.BG)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(16), dp(20), dp(16), dp(30))
        scroll.addView(list, ViewGroup.LayoutParams(MATCH, WRAP))
        setContentView(scroll)

        val title = TextView(this)
        title.text = "Ilovalar"
        title.textSize = 30f
        title.setTextColor(Neu.TEXT)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        list.addView(title, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(8) })
        val sub = TextView(this)
        sub.text = "Ochish uchun bosing · 1 daqiqadan keyin soat o'zi qaytadi"
        sub.textSize = 14f
        sub.setTextColor(Neu.MUTED)
        list.addView(sub, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(8); topMargin = dp(4); bottomMargin = dp(10) })

        val pm = packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps: List<ResolveInfo> = pm.queryIntentActivities(main, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase(Locale.ROOT) }

        val dm = resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val cols = (widthDp / 110f).toInt().coerceIn(3, 8)
        var row: LinearLayout? = null
        for ((i, ri) in apps.withIndex()) {
            if (i % cols == 0) {
                row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                list.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) })
            }
            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            cell.gravity = Gravity.CENTER_HORIZONTAL
            cell.setPadding(dp(6), dp(16), dp(6), dp(16))
            Neu.apply(cell, dp(22).toFloat(), false, dp(6).toFloat())
            val ic = ImageView(this)
            try { ic.setImageDrawable(ri.loadIcon(pm)) } catch (e: Exception) { }
            cell.addView(ic, LinearLayout.LayoutParams(dp(48), dp(48)))
            val name = TextView(this)
            name.text = ri.loadLabel(pm)
            name.textSize = 13f
            name.setTextColor(Neu.TEXT)
            name.gravity = Gravity.CENTER
            name.maxLines = 2
            name.ellipsize = TextUtils.TruncateAt.END
            cell.addView(name, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })
            val pkg = ri.activityInfo.packageName
            val cls = ri.activityInfo.name
            cell.setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClassName(pkg, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
                    finish()
                } catch (e: Exception) { }
            }
            row?.addView(cell, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
        }
        // Oxirgi qatorni to'ldirish (kataklar bir xil kenglikda bo'lishi uchun)
        val rem = apps.size % cols
        if (rem != 0) for (k in 0 until cols - rem) {
            row?.addView(LinearLayout(this), LinearLayout.LayoutParams(0, WRAP, 1f))
        }
    }

    override fun onResume() {
        super.onResume()
        h.removeCallbacks(idle)
        h.postDelayed(idle, 60000L)
    }

    override fun onPause() {
        h.removeCallbacks(idle)
        super.onPause()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        h.removeCallbacks(idle)
        h.postDelayed(idle, 60000L)
    }
}
