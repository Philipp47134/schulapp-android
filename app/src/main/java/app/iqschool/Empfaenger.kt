package app.iqschool

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.graphics.Color
import android.net.Uri
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** Aktualisiert beide Widgets. */
object Widgets {
    fun alle(ctx: Context) {
        TagesplanWidget.aktualisieren(ctx)
        StundenplanWidget.aktualisieren(ctx)
    }

    fun oeffnenVorlage(ctx: Context): PendingIntent =
        PendingIntent.getActivity(
            ctx, 3, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

    fun oeffnen(ctx: Context): PendingIntent =
        PendingIntent.getActivity(
            ctx, 2, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun zeit(m: Int): String = "%02d:%02d".format(m / 60, m % 60)
}

/** Wird vom Wecker gerufen: Erinnerung anzeigen und Widgets auffrischen. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.getBooleanExtra("notiz", false)) {
            Planer.zeigen(
                ctx,
                intent.getStringExtra("titel") ?: "",
                intent.getStringExtra("text") ?: "",
                intent.getBooleanExtra("ton", true)
            )
        }
        Widgets.alle(ctx)
    }
}

/** Nach Neustart, App-Update oder Zeitänderung: Wecker neu stellen. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Planer.neuPlanen(ctx)
        Widgets.alle(ctx)
    }
}

// ------------------------------------------------------------------ Widget „Tagesplan“

class TagesplanWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        zeichnen(ctx, mgr, ids)
    }

    companion object {
        fun aktualisieren(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            zeichnen(ctx, mgr, mgr.getAppWidgetIds(ComponentName(ctx, TagesplanWidget::class.java)))
        }

        private fun zeichnen(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val heute = LocalDate.now()
            val wt = heute.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMAN)
            for (id in ids) {
                val v = RemoteViews(ctx.packageName, R.layout.widget_tagesplan)
                v.setTextViewText(R.id.titel, "Heute · $wt ${heute.dayOfMonth}.${heute.monthValue}.")
                v.setOnClickPendingIntent(R.id.titel, Widgets.oeffnen(ctx))
                val dienst = Intent(ctx, TagesplanService::class.java)
                dienst.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                dienst.data = Uri.parse(dienst.toUri(Intent.URI_INTENT_SCHEME))
                v.setRemoteAdapter(R.id.liste, dienst)
                v.setPendingIntentTemplate(R.id.liste, Widgets.oeffnenVorlage(ctx))
                mgr.updateAppWidget(id, v)
            }
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.liste)
        }
    }
}

class TagesplanService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = TagesplanFabrik(applicationContext)
}

private class TagesplanFabrik(private val ctx: Context) : RemoteViewsService.RemoteViewsFactory {
    private class Zeile(val text: String, val laeuft: Boolean)

    private var zeilen: List<Zeile> = emptyList()

    override fun onCreate() {}
    override fun onDestroy() {}
    override fun getCount(): Int = zeilen.size
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = true

    override fun onDataSetChanged() {
        val tag = Planer.laden(ctx)?.optJSONObject("tage")?.optJSONObject(LocalDate.now().toString())
        val bl = tag?.optJSONArray("b")
        if (bl == null) {
            zeilen = listOf(Zeile("Öffne die App einmal, damit der Plan geladen wird.", false))
            return
        }
        val jetzt = LocalTime.now().let { it.hour * 60 + it.minute }
        val liste = ArrayList<Zeile>()
        for (i in 0 until bl.length()) {
            val b = bl.getJSONArray(i)
            val von = b.getInt(0)
            val bis = b.getInt(1)
            if (bis <= jetzt) continue
            val laeuft = von <= jetzt
            liste.add(Zeile((if (laeuft) "▶ " else "") + Widgets.zeit(von) + "–" + Widgets.zeit(bis) + "  " + b.getString(3), laeuft))
        }
        if (liste.isEmpty()) liste.add(Zeile("Für heute ist alles geschafft.", false))
        zeilen = liste
    }

    override fun getViewAt(position: Int): RemoteViews {
        val z = zeilen[position]
        val v = RemoteViews(ctx.packageName, R.layout.item_zeile)
        v.setTextViewText(R.id.t, z.text)
        v.setTextColor(R.id.t, if (z.laeuft) Color.WHITE else Color.parseColor("#C5D0DC"))
        v.setOnClickFillInIntent(R.id.t, Intent())
        return v
    }
}

// ------------------------------------------------------------------ Widget „Stundenplan“

class StundenplanWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        zeichnen(ctx, mgr, ids)
    }

    companion object {
        fun aktualisieren(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            zeichnen(ctx, mgr, mgr.getAppWidgetIds(ComponentName(ctx, StundenplanWidget::class.java)))
        }

        private fun zeichnen(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            for (id in ids) {
                val v = RemoteViews(ctx.packageName, R.layout.widget_stundenplan)
                v.setOnClickPendingIntent(R.id.titel, Widgets.oeffnen(ctx))
                val dienst = Intent(ctx, StundenplanService::class.java)
                dienst.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                dienst.data = Uri.parse(dienst.toUri(Intent.URI_INTENT_SCHEME))
                v.setRemoteAdapter(R.id.liste, dienst)
                v.setPendingIntentTemplate(R.id.liste, Widgets.oeffnenVorlage(ctx))
                mgr.updateAppWidget(id, v)
            }
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.liste)
        }
    }
}

class StundenplanService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = StundenplanFabrik(applicationContext)
}

private class StundenplanFabrik(private val ctx: Context) : RemoteViewsService.RemoteViewsFactory {
    /** Eine Tabellenzeile: Spalte 0 = Stunde/Zeit, 1..5 = Mo..Fr. */
    private class Zeile(val zellen: List<String>, val kopf: Boolean)

    private var zeilen: List<Zeile> = emptyList()
    private var heuteSpalte = 0

    override fun onCreate() {}
    override fun onDestroy() {}
    override fun getCount(): Int = zeilen.size
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = true

    override fun onDataSetChanged() {
        heuteSpalte = LocalDate.now().dayOfWeek.value // 1 = Montag ... 5 = Freitag
        val sp = Planer.laden(ctx)?.optJSONObject("sp")
        val raster = sp?.optJSONArray("raster")
        if (sp == null || raster == null || raster.length() == 0) {
            zeilen = listOf(Zeile(listOf("Öffne die App einmal, damit der Stundenplan geladen wird.", "", "", "", "", ""), false))
            return
        }
        val tage = sp.optJSONObject("tage") ?: org.json.JSONObject()
        val liste = ArrayList<Zeile>()
        liste.add(Zeile(listOf("", "Mo", "Di", "Mi", "Do", "Fr"), true))
        for (i in 0 until raster.length()) {
            val r = raster.getJSONArray(i)
            val zellen = ArrayList<String>()
            zellen.add("${i + 1} ${r.getString(0)}")
            for (wd in 1..5) {
                zellen.add(tage.optJSONObject(wd.toString())?.optString((i + 1).toString(), "") ?: "")
            }
            liste.add(Zeile(zellen, false))
        }
        zeilen = liste
    }

    override fun getViewAt(position: Int): RemoteViews {
        val z = zeilen[position]
        val v = RemoteViews(ctx.packageName, R.layout.item_stunde)
        val ids = intArrayOf(R.id.s0, R.id.s1, R.id.s2, R.id.s3, R.id.s4, R.id.s5)
        for (i in ids.indices) {
            v.setTextViewText(ids[i], z.zellen.getOrElse(i) { "" })
            val farbe = when {
                i == 0 -> Color.parseColor("#8FA1B2")
                i == heuteSpalte -> Color.parseColor("#00F2FF")
                z.kopf -> Color.parseColor("#8FA1B2")
                else -> Color.parseColor("#DFE7EF")
            }
            v.setTextColor(ids[i], farbe)
        }
        v.setOnClickFillInIntent(R.id.s0, Intent())
        return v
    }
}
