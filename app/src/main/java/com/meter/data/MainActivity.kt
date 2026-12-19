package com.meter.data

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    companion object { const val MB = 1048576.0 } // الميجا بمعنى 1024×1024 كما في أغلب أنظمة الكروت

    private val h = Handler(Looper.getMainLooper())
    private lateinit var out: TextView
    private lateinit var name: EditText
    private lateinit var size: EditText
    private lateinit var left: EditText
    private val p by lazy { getSharedPreferences("meter", Context.MODE_PRIVATE) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(40, 60, 40, 40)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        fun field(hint: String, num: Boolean, key: String) = EditText(this).apply {
            this.hint = hint
            if (num) inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(p.getString(key, "")); col.addView(this)
        }
        fun btn(t: String, a: () -> Unit) = Button(this).apply { text = t; setOnClickListener { a() }; col.addView(this) }
        name = field("اسم الكرت أو رقمه", false, "name")
        size = field("حجم الكرت (ميجا) مثل 2000", true, "size")
        btn("ابدأ القياس") { start() }
        btn("إيقاف") { stop() }
        btn("تصفير العداد") { reset() }
        left = field("المتبقي الظاهر في صفحة الكرت الآن (ميجا)", true, "left")
        out = TextView(this).apply { textSize = 18f; setPadding(0, 30, 0, 0); col.addView(this) }
        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun save() {
        p.edit().putString("name", name.text.toString()).putString("size", size.text.toString())
            .putString("left", left.text.toString()).apply()
    }
    private fun start() {
        save(); p.edit().putBoolean("on", true).apply()
        startForegroundService(Intent(this, MeterService::class.java))
    }
    private fun stop() {
        stopService(Intent(this, MeterService::class.java))
        p.edit().putBoolean("on", false).remove("lr").remove("lt").apply() // يمنع احتساب ما بين الإيقاف والتشغيل
    }
    private fun reset() { p.edit().putLong("rx", 0).putLong("tx", 0).remove("lr").remove("lt").apply() }

    private val ui = object : Runnable {
        override fun run() { render(); h.postDelayed(this, 1000) }
    }
    override fun onResume() { super.onResume(); h.post(ui) }
    override fun onPause() { save(); h.removeCallbacks(ui); super.onPause() }

    private fun render() {
        val rx = p.getLong("rx", 0) / MB; val tx = p.getLong("tx", 0) / MB; val tot = rx + tx
        val card = size.text.toString().toDoubleOrNull()
        val rem = left.text.toString().toDoubleOrNull()
        val sb = StringBuilder()
        sb.append(if (p.getBoolean("on", false)) "الحالة: يعمل\n\n" else "الحالة: متوقف\n\n")
        sb.append("تنزيل: %.2f ميجا\nرفع: %.2f ميجا\n".format(rx, tx))
        sb.append("الإجمالي الفعلي: %.2f ميجا\n".format(tot))
        if (card != null) sb.append("المتبقي حسب القياس: %.2f ميجا\n".format(card - tot))
        if (card != null && rem != null) {
            val ded = card - rem
            sb.append("\nخصم الكرت: %.2f ميجا\n".format(ded))
            if (tot >= 1) {
                val r = ded / tot
                sb.append("النسبة (الكرت ÷ الفعلي): ×%.2f\n".format(r))
                sb.append(when {
                    r <= 1.15 -> "الحكم: طبيعي"
                    r <= 1.5 -> "الحكم: مرتفع، أعد القياس"
                    else -> "الحكم: تضخيم واضح"
                })
            }
        }
        out.text = sb.toString()
    }
}
