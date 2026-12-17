package app.iqschool

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/** Speichert den Plan der Web-App und stellt daraus Erinnerungen (Wecker) und Widget-Updates. */
object Planer {
    private const val PREFS = "iq"
    private const val KANAL_TON = "erinnerung_ton"
    private const val KANAL_STUMM = "erinnerung_stumm"

    private class Ereignis(val zeit: Long, val notiz: Boolean, val titel: String, val text: String)

    fun speichern(ctx: Context, json: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("plan", json).apply()
    }

    fun laden(ctx: Context): JSONObject? {
        val s = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("plan", null) ?: return null
        return try {
            JSONObject(s)
        } catch (e: Exception) {
            null
        }
    }

    private fun pi(ctx: Context, nr: Int, extras: Intent?): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).setAction("app.iqschool.WECKER")
        if (extras != null) i.putExtras(extras)
        return PendingIntent.getBroadcast(ctx, 2000 + nr, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun neuPlanen(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        // alte Wecker löschen
        val alt = prefs.getInt("anzahl", 0)
        for (i in 0 until alt) am.cancel(pi(ctx, i, null))

        val plan = laden(ctx)
        if (plan == null) {
            prefs.edit().putInt("anzahl", 0).apply()
            return
        }

        val jetzt = System.currentTimeMillis()
        val erinnern = plan.optBoolean("erinnern", true)
        val ton = plan.optBoolean("ton", true)
        val tage = plan.optJSONObject("tage") ?: JSONObject()
        val zone = ZoneId.systemDefault()
        val liste = ArrayList<Ereignis>()

        for (key in tage.keys()) {
            val tag = try {
                LocalDate.parse(key)
            } catch (e: Exception) {
                continue
            }
            val start = tag.atStartOfDay(zone).toInstant().toEpochMilli()
            val t = tage.getJSONObject(key)

            // Widget neu zeichnen, wenn ein Block beginnt oder endet
            val bl = t.optJSONArray("b")
            if (bl != null) {
                for (i in 0 until bl.length()) {
                    val b = bl.getJSONArray(i)
                    for (m in intArrayOf(b.getInt(0), b.getInt(1))) {
                        val z = start + m * 60000L
                        if (z > jetzt) liste.add(Ereignis(z, false, "", ""))
                    }
                }
            }
            // Erinnerungen
            val rr = t.optJSONArray("r")
            if (erinnern && rr != null) {
                for (i in 0 until rr.length()) {
                    val r = rr.getJSONArray(i)
                    val z = start + r.getInt(0) * 60000L
                    if (z > jetzt) liste.add(Ereignis(z, true, r.getString(1), r.getString(2)))
                }
            }
        }

        liste.sortBy { it.zeit }
        val auswahl = ArrayList<Ereignis>()
        var letzteMinute = -1L
        for (e in liste) {
            if (!e.notiz) {
                val min = e.zeit / 60000L
                if (min == letzteMinute) continue
                letzteMinute = min
            }
            auswahl.add(e)
            if (auswahl.size >= 90) break
        }

        val exakt = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        for ((i, e) in auswahl.withIndex()) {
            val extras = Intent()
                .putExtra("notiz", e.notiz)
                .putExtra("titel", e.titel)
                .putExtra("text", e.text)
                .putExtra("ton", ton)
            val p = pi(ctx, i, extras)
            if (exakt) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, e.zeit, p)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, e.zeit, p)
        }
        prefs.edit().putInt("anzahl", auswahl.size).apply()
    }

    private fun kanaele(nm: NotificationManager) {
        if (nm.getNotificationChannel(KANAL_TON) == null) {
            val k = NotificationChannel(KANAL_TON, "Erinnerungen (mit Ton)", NotificationManager.IMPORTANCE_HIGH)
            k.enableVibration(true)
            nm.createNotificationChannel(k)
        }
        if (nm.getNotificationChannel(KANAL_STUMM) == null) {
            val k = NotificationChannel(KANAL_STUMM, "Erinnerungen (leise)", NotificationManager.IMPORTANCE_DEFAULT)
            k.setSound(null, null)
            k.enableVibration(true)
            nm.createNotificationChannel(k)
        }
    }

    fun zeigen(ctx: Context, titel: String, text: String, ton: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        kanaele(nm)
        val oeffnen = PendingIntent.getActivity(
            ctx, 1,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, if (ton) KANAL_TON else KANAL_STUMM)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(titel)
            .setContentText(text)
            .setContentIntent(oeffnen)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        nm.notify((System.currentTimeMillis() % 100000L).toInt(), n)
    }
}
