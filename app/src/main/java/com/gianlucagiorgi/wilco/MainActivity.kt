package com.gianlucagiorgi.wilco

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import com.gianlucagiorgi.wilco.data.Agenda
import com.gianlucagiorgi.wilco.data.Settings
import com.gianlucagiorgi.wilco.data.Store
import com.gianlucagiorgi.wilco.link.WilcoLink
import com.gianlucagiorgi.wilco.notify.Notifier
import com.gianlucagiorgi.wilco.notify.SyncWorker
import com.gianlucagiorgi.wilco.ui.Accent
import com.gianlucagiorgi.wilco.ui.AgendaScreen
import com.gianlucagiorgi.wilco.ui.AssistantScreen
import com.gianlucagiorgi.wilco.ui.BriefingScreen
import com.gianlucagiorgi.wilco.ui.DeadlinesScreen
import com.gianlucagiorgi.wilco.ui.DebriefScreen
import com.gianlucagiorgi.wilco.ui.Dim
import com.gianlucagiorgi.wilco.ui.InOutScreen
import com.gianlucagiorgi.wilco.ui.OnboardingScreen
import com.gianlucagiorgi.wilco.ui.SettingsScreen
import com.gianlucagiorgi.wilco.ui.WilcoTheme
import com.gianlucagiorgi.wilco.widget.AgendaWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

class WilcoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this); WilcoLink.init(this); com.gianlucagiorgi.wilco.data.Feedback.init(this)
        Notifier.channels(this); Notifier.scheduleAll(this)
        SyncWorker.schedule(this)
    }
}

/** Schermate sopra le schede (come i fogli su iPhone). */
enum class Sheet { NONE, BRIEFING, DEBRIEF, SETTINGS, REVIEW }

object Nav {
    val tab = MutableStateFlow(0)
    val sheet = MutableStateFlow(Sheet.NONE)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // prova automatica sul telefono virtuale (solo build di prova)
        val selfTest = BuildConfig.DEBUG && intent?.getBooleanExtra("wilcotest", false) == true
        if (selfTest) SelfTest.prepare()
        handle(intent)
        com.gianlucagiorgi.wilco.data.TextSize.current
        setContent {
            WilcoTheme {
                // dimensione del testo scelta in Impostazioni → Aspetto
                val size by com.gianlucagiorgi.wilco.data.TextSize.flow.collectAsState()
                val d = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale * size.scale),
                ) { Root() }
            }
        }
        if (selfTest) lifecycleScope.launch { SelfTest.run(this@MainActivity) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    override fun onResume() {
        super.onResume()
        Store.bump()
        lifecycleScope.launch { WilcoLink.sync(); AgendaWidget.refresh(this@MainActivity); Notifier.scheduleAll(this@MainActivity) }
    }

    private fun handle(i: Intent?) {
        when (i?.getStringExtra("open")) {
            "briefing" -> Nav.sheet.value = Sheet.BRIEFING
            "debrief" -> Nav.sheet.value = Sheet.DEBRIEF
            "deadlines" -> Nav.tab.value = 1
            "inbox" -> Nav.tab.value = 2
            "review" -> Nav.sheet.value = Sheet.REVIEW
            "agenda" -> Nav.tab.value = 0
        }
        val u: Uri = i?.data ?: return
        if (u.path?.contains("d/") == true || u.host == "d") {
            // wilco://d/<id>#k=… oppure https://…/d/<id>#k=…
            lifecycleScope.launch {
                val msg = WilcoLink.claim(u)
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                Nav.tab.value = 2
            }
        }
    }
}

@Composable
fun Root() {
    var onboarded by remember { mutableStateOf(Settings.onboarded) }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { Store.bump() }
    LaunchedEffect(onboarded) {
        if (onboarded) {
            val list = mutableListOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
            if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
            perms.launch(list.toTypedArray())
        }
    }
    if (!onboarded) { OnboardingScreen { Settings.onboarded = true; onboarded = true }; return }
    var profiled by remember { mutableStateOf(com.gianlucagiorgi.wilco.data.Features.profileChosen) }
    if (!profiled) { com.gianlucagiorgi.wilco.ui.ProfilePickScreen { profiled = true; Notifier.scheduleAll(com.gianlucagiorgi.wilco.data.Feedback.context()!!) }; return }

    val tab by Nav.tab.collectAsState()
    val sheet by Nav.sheet.collectAsState()
    val tasks by Store.tasks.collectAsState()
    val deadlines = tasks.count { it.deadline && !it.done }
    // In & Out: cose che aspettano una mia risposta
    com.gianlucagiorgi.wilco.ui.storeVersion()
    val pend = com.gianlucagiorgi.wilco.link.WilcoLink.pending
    val waiting = tasks.count { it.id in pend && !it.done } + com.gianlucagiorgi.wilco.link.WilcoLink.events.size +
        com.gianlucagiorgi.wilco.link.WilcoLink.replies.size + com.gianlucagiorgi.wilco.link.WilcoLink.declinedUnseen.size

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Scaffold(
            containerColor = Color.Black,
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF111111)) {
                    val colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = Color.Transparent,
                        unselectedIconColor = Color.White, unselectedTextColor = Color.White,
                    )
                    NavigationBarItem(tab == 0, { Nav.tab.value = 0 }, { Icon(Icons.Default.CalendarMonth, null) }, label = { Text("Agenda") }, colors = colors)
                    NavigationBarItem(tab == 1, { Nav.tab.value = 1 }, {
                        BadgedBox(badge = { if (deadlines > 0) Badge(containerColor = Accent) { Text("$deadlines", color = Color.Black) } }) {
                            Icon(Icons.Default.HourglassBottom, null)
                        }
                    }, label = { Text("Scadenze") }, colors = colors)
                    NavigationBarItem(tab == 2, { Nav.tab.value = 2 }, {
                        BadgedBox(badge = { if (waiting > 0) Badge(containerColor = Accent) { Text("$waiting", color = Color.Black) } }) {
                            Icon(Icons.Default.SwapHoriz, null)
                        }
                    }, label = { Text("In & Out") }, colors = colors)
                    NavigationBarItem(tab == 3, { Nav.tab.value = 3 }, { Icon(Icons.Default.AutoAwesome, null) }, label = { Text("Assistente") }, colors = colors)
                }
            },
        ) { pad ->
            Box(Modifier.padding(pad)) {
                when (tab) {
                    0 -> AgendaScreen()
                    1 -> DeadlinesScreen()
                    2 -> InOutScreen()
                    else -> AssistantScreen()
                }
            }
        }
        when (sheet) {
            Sheet.BRIEFING -> BriefingScreen { Nav.sheet.value = Sheet.NONE }
            Sheet.DEBRIEF -> DebriefScreen { Nav.sheet.value = Sheet.NONE }
            Sheet.SETTINGS -> SettingsScreen { Nav.sheet.value = Sheet.NONE }
            Sheet.REVIEW -> com.gianlucagiorgi.wilco.ui.ReviewScreen { Nav.sheet.value = Sheet.NONE }
            Sheet.NONE -> {}
        }
        com.gianlucagiorgi.wilco.ui.ResendHost()
        com.gianlucagiorgi.wilco.ui.BannerHost()
        com.gianlucagiorgi.wilco.ui.CelebrationHost()
    }
}

