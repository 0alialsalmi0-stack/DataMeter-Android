package com.meter.data

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.TrafficStats
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * يقرأ عدّادات النواة (TrafficStats) كل ثانية، ويحسب بايتات Wi-Fi فقط:
 * Wi-Fi = (إجمالي كل الواجهات) - (بيانات الجوال).
 * ما يُجمع يُحفظ في SharedPreferences فلا يضيع إذا أُغلق التطبيق.
 */
class MeterService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var p: android.content.SharedPreferences
    private lateinit var nm: NotificationManager
    private val tick = object : Runnable {
        override fun run() { update(); h.postDelayed(this, 1000) }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        p = getSharedPreferences("meter", Context.MODE_PRIVATE)
        nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("meter", "العداد", NotificationManager.IMPORTANCE_LOW))
        val n = note("يعمل العدّاد")
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(1, n)
        h.removeCallbacks(tick)
        h.post(tick)
        return START_STICKY
    }

    override fun onDestroy() { h.removeCallbacks(tick); super.onDestroy() }

    private fun note(t: String): Notification =
        Notification.Builder(this, "meter").setContentTitle("عداد الميجا")
            .setContentText(t).setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOnlyAlertOnce(true).setOngoing(true).build()

    private fun update() {
        val tr = TrafficStats.getTotalRxBytes(); val tt = TrafficStats.getTotalTxBytes()
        if (tr == TrafficStats.UNSUPPORTED.toLong() || tt == TrafficStats.UNSUPPORTED.toLong()) return
        val rr = tr - TrafficStats.getMobileRxBytes()
        val rt = tt - TrafficStats.getMobileTxBytes()
        var lr = p.getLong("lr", -1L); var lt = p.getLong("lt", -1L)
        if (lr < 0 || lt < 0) { lr = rr; lt = rt }
        val dr = delta(rr, lr); val dt = delta(rt, lt)
        val rx = p.getLong("rx", 0L) + dr
        val tx = p.getLong("tx", 0L) + dt
        p.edit().putLong("rx", rx).putLong("tx", tx).putLong("lr", rr).putLong("lt", rt).apply()
        nm.notify(1, note("المستهلك: %.1f ميجا".format((rx + tx) / MainActivity.MB)))
    }

    // انخفاض صغير = اختلاف توقيت قراءة العدادين فنتجاهله، وانخفاض كبير = إعادة تشغيل الهاتف
    private fun delta(now: Long, last: Long): Long =
        if (now >= last) now - last else if (last - now < 1_000_000L) 0L else now
}
