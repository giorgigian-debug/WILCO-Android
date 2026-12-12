package com.gianlucagiorgi.wilco.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gianlucagiorgi.wilco.MainActivity
import com.gianlucagiorgi.wilco.data.Agenda
import com.gianlucagiorgi.wilco.data.Fmt
import com.gianlucagiorgi.wilco.data.Settings
import com.gianlucagiorgi.wilco.data.Store
import com.gianlucagiorgi.wilco.link.WilcoLink
import com.gianlucagiorgi.wilco.widget.AgendaWidget
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

object Notifier {
    const val CH_MAIN = "wilco"
    const val CH_BRIEF = "brief"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_MAIN, "Deleghe e scadenze", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_BRIEF, "Briefing e debriefing", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun show(ctx: Context, title: String, body: String, open: String = "inbox", channel: String = CH_MAIN) {
        if (!allowed(ctx)) return
        val pi = PendingIntent.getActivity(
            ctx, open.hashCode(), Intent(ctx, MainActivity::class.java).putExtra("open", open).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setColor(0xFFFF9500.toInt())
            .setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pi).setAutoCancel(true).build()
        runCatching { NotificationManagerCompat.from(ctx).notify((title + body + System.nanoTime()).hashCode(), n) }
    }

    /** Briefing, debriefing e avvisi delle scadenze: si riprogrammano a ogni modifica e ogni giorno. */
    fun scheduleAll(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        fun at(kind: String, whenAt: LocalDateTime, req: Int, extra: String = "") {
            val pi = PendingIntent.getBroadcast(ctx, req, Intent(ctx, AlarmReceiver::class.java).putExtra("kind", kind).putExtra("extra", extra),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            am.cancel(pi)
            if (whenAt.isBefore(LocalDateTime.now())) return
            // inesatto ma senza permessi speciali: Android lo consegna entro pochi minuti
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt.atZone(Agenda.zone).toInstant().toEpochMilli(), pi)
        }
        fun next(min: Int): LocalDateTime {
            val t = LocalDate.now().atTime(LocalTime.of(min / 60, min % 60))
            return if (t.isAfter(LocalDateTime.now())) t else t.plusDays(1)
        }
        if (Settings.briefingOn) at("brief", next(Settings.briefingMin), 1) else at("brief", LocalDateTime.MIN, 1)
        if (Settings.debriefOn) at("debrief", next(Settings.debriefMin), 2) else at("debrief", LocalDateTime.MIN, 2)
        // revisione settimanale: venerdì alle 18:00
        val friday = LocalDate.now().with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.FRIDAY)).atTime(18, 0)
            .let { if (it.isAfter(LocalDateTime.now())) it else it.plusWeeks(1) }
        at("weekly", if (com.gianlucagiorgi.wilco.data.Features.WEEKLY.on) friday else LocalDateTime.MIN, 3)
        // solleciti automatici delle deleghe: alle 9:00 del giorno di sollecito
        var fu = 500
        if (com.gianlucagiorgi.wilco.data.Features.AUTO_FOLLOW_UP.on)
            Store.tasks.value.filter { it.person != null && !it.done }.take(50).forEach { t ->
                val d = t.followUp ?: t.due ?: LocalDate.now().plusDays(1)
                at("follow", (if (d.isAfter(LocalDate.now())) d else LocalDate.now()).atTime(9, 0).let { w ->
                    if (w.isAfter(LocalDateTime.now())) w else LocalDateTime.now().plusMinutes(1) }, fu++, t.id)
            }
        for (r in fu until 550) at("follow", LocalDateTime.MIN, r)
        // scadenze: avvisi X giorni prima alle 9:00 e il giorno stesso
        var req = 100
        Store.tasks.value.filter { it.deadline && !it.done && it.due != null }.forEach { t ->
            (t.warnDays + 0).distinct().forEach { d ->
                at("due", t.due!!.minusDays(d.toLong()).atTime(9, 0), req++, t.id + "|" + d)
            }
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        Store.init(ctx)
        val today = LocalDate.now()
        when (i.getStringExtra("kind")) {
            "brief" -> {
                val items = Agenda.items(ctx, today, today).filter { !it.done }
                val first = items.firstOrNull { it.hasTime && !it.allDay }
                Notifier.show(ctx, "BRIEFING di OGGI",
                    "${items.size} impegni" + (first?.let { " · si parte alle ${it.start.format(Fmt.time)} con ${it.displayTitle}" } ?: ""),
                    "briefing", Notifier.CH_BRIEF)
            }
            "debrief" -> {
                val all = Agenda.items(ctx, today, today)
                val open = all.count { !it.done }
                Notifier.show(ctx, "DEBRIEFING di OGGI",
                    if (open == 0) "Giornata chiusa: ${all.size}/${all.size} fatti." else "Ti mancano $open cose per chiudere la giornata.",
                    "debrief", Notifier.CH_BRIEF)
            }
            "weekly" -> Notifier.show(ctx, "REVISIONE SETTIMANALE", "Chiusi, slittati e cronici della settimana: 2 minuti per decidere.", "review", Notifier.CH_BRIEF)
            "follow" -> Store.task(i.getStringExtra("extra") ?: "")?.takeIf { !it.done && it.person != null }?.let { t ->
                Notifier.show(ctx, "Sollecita ${t.person}", t.title + (t.due?.let { " · entro il " + it.format(Fmt.dmy) } ?: ""), "inbox")
                Store.upsert(t.copy(followUp = LocalDate.now().plusDays(com.gianlucagiorgi.wilco.data.Features.followUpDays.toLong())))
            }
            "due" -> {
                val (id, d) = (i.getStringExtra("extra") ?: "|").split("|").let { it[0] to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
                Store.task(id)?.takeIf { !it.done }?.let {
                    Notifier.show(ctx, if (d == 0) "Scade oggi: ${it.title}" else "Scadenza tra $d giorni", it.title, "deadlines")
                }
            }
        }
        Notifier.scheduleAll(ctx)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) { Store.init(ctx); Notifier.scheduleAll(ctx) }
}

/** Ogni 15 minuti: messaggi WILCO Link e widget aggiornato. (Con FCM diventerà istantaneo.) */
class SyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        Store.init(applicationContext); WilcoLink.init(applicationContext)
        WilcoLink.sync()
        AgendaWidget.refresh(applicationContext)
        return Result.success()
    }
    companion object {
        fun schedule(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            "sync", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build())
    }
}
