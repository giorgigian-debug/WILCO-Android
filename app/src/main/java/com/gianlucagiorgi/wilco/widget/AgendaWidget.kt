package com.gianlucagiorgi.wilco.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.gianlucagiorgi.wilco.MainActivity
import com.gianlucagiorgi.wilco.data.Agenda
import com.gianlucagiorgi.wilco.data.AgendaItem
import com.gianlucagiorgi.wilco.data.Fmt
import com.gianlucagiorgi.wilco.data.Store
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val Accent = Color(0xFFFF9500)
private val Bg = Color(0xFF1C1C1E)
private val Dim = Color(0xFF8E8E93)

/** Widget Home: oggi con la linea rossa dell'ora, poi DOMANI. */
/** il testo del widget segue la dimensione scelta per l'app */
private var k = 0.92f
private fun sz(v: Int) = (v * k / 0.92f).sp

class AgendaWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        k = com.gianlucagiorgi.wilco.data.TextSize.current.scale
        val today = LocalDate.now()
        val items = Agenda.items(context, today, today.plusDays(1))
        val backlog = Agenda.backlog(context).size
        provideContent { Content(items, today, backlog) }
    }

    @Composable
    private fun Content(items: List<AgendaItem>, today: LocalDate, backlog: Int) {
        val now = LocalDateTime.now()
        val todayItems = items.filter { it.day == today }
        val tomorrow = items.filter { it.day == today.plusDays(1) }
        val done = todayItems.count { it.done }
        Column(
            GlanceModifier.fillMaxSize().background(Bg).cornerRadius(22.dp).padding(14.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(today.format(DateTimeFormatter.ofPattern("EEE d MMM", Fmt.it)).uppercase(),
                    style = TextStyle(color = ColorProvider(Color.White), fontSize = sz(20), fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.defaultWeight())
                Text("$done/${todayItems.size}", style = TextStyle(color = ColorProvider(Accent), fontSize = sz(14), fontWeight = FontWeight.Bold))
            }
            if (backlog > 0) Text("$backlog da spuntare",
                modifier = GlanceModifier.padding(top = 4.dp).clickable(actionStartActivity<MainActivity>(actionParametersOf(openKey to "agenda"))),
                style = TextStyle(color = ColorProvider(Accent), fontSize = sz(13), fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.height(8.dp))
            LazyColumn {
                var lineDrawn = false
                todayItems.forEach { it ->
                    if (!lineDrawn && it.hasTime && !it.allDay && it.start.isAfter(now)) {
                        lineDrawn = true
                        item { Box(GlanceModifier.fillMaxWidth().height(2.dp).background(Color(0xFFFF3B30))) {} }
                    }
                    item { Line(it) }
                }
                if (!lineDrawn) item { Box(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp)) { Box(GlanceModifier.fillMaxWidth().height(2.dp).background(Color(0xFFFF3B30))) {} } }
                item {
                    Text("DOMANI", modifier = GlanceModifier.padding(top = 8.dp, bottom = 4.dp),
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = sz(13), fontWeight = FontWeight.Bold))
                }
                if (tomorrow.isEmpty()) item { Text("Niente in agenda", style = TextStyle(color = ColorProvider(Dim), fontSize = sz(13))) }
                tomorrow.forEach { item { Line(it) } }
            }
        }
    }

    @Composable
    private fun Line(it: AgendaItem) {
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            // spunta direttamente dal widget
            Box(GlanceModifier.size(22.dp).clickable(actionRunCallback<ToggleFromWidget>(actionParametersOf(ToggleFromWidget.idKey to it.id))),
                contentAlignment = Alignment.Center) {
                Box(GlanceModifier.size(14.dp).cornerRadius(if (it.kind == AgendaItem.Kind.TASK) 7.dp else 3.dp)
                    .background(if (it.done) Color(it.color) else Color(it.color).copy(alpha = 0.25f))) {}
            }
            Spacer(GlanceModifier.width(8.dp))
            Text(if (it.hasTime && !it.allDay) it.start.format(Fmt.time) else "All day",
                modifier = GlanceModifier.width(52.dp),
                style = TextStyle(color = ColorProvider(Dim), fontSize = sz(13)))
            Text(it.displayTitle, maxLines = 1,
                style = TextStyle(color = ColorProvider(if (it.done) Dim else Color.White), fontSize = sz(14), fontWeight = FontWeight.Bold))
        }
    }

    companion object {
        suspend fun refresh(ctx: Context) { runCatching { AgendaWidget().updateAll(ctx) } }
    }
}

private val openKey = ActionParameters.Key<String>("open")

/** Tocco sulla casella nel widget: spunta senza aprire l'app. */
class ToggleFromWidget : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Store.init(context); com.gianlucagiorgi.wilco.data.Feedback.init(context)
        val id = parameters[idKey] ?: return
        val today = LocalDate.now()
        Agenda.items(context, today.minusDays(1), today.plusDays(1)).firstOrNull { it.id == id }?.let { Agenda.toggle(it) }
        AgendaWidget().updateAll(context)
    }
    companion object { val idKey = ActionParameters.Key<String>("id") }
}

class AgendaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AgendaWidget()
}
