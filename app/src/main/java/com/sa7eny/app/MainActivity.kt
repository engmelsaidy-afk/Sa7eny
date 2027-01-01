package com.sa7eny.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

private enum class Screen { HOME, EDIT, PLACE, TONES, GENTLE, SETTINGS, TEST, TEST_TONE, TEST_GENTLE, PRACTICE }

/** What the screens show; reloaded from [Store] whenever the app comes back. */
class AppState(private val c: Context) {
    val store = Store(c)
    var alarms by mutableStateOf(store.alarms)
    var place by mutableStateOf(store.place)
    var arabic by mutableStateOf(store.arabic)
    var theme by mutableStateOf(store.theme)
    var test by mutableStateOf(store.test)
    fun saveTest(t: TestSetup) { test = t; store.test = t }
    var missing by mutableStateOf(emptyList<Need>())
    var now by mutableLongStateOf(System.currentTimeMillis())

    fun reload() {
        alarms = store.alarms
        missing = Need.missing(c)
        now = System.currentTimeMillis()
    }

    fun save(a: Alarm) { Scheduler.save(c, a); reload() }
    fun delete(a: Alarm) { Scheduler.delete(c, a); reload() }
    fun setPlace2(p: Place) {
        place = p; store.place = p
        alarms.filter { it.fajr }.forEach { store.setDueAt(it.id, 0) }
        Scheduler.sync(c); reload()
    }
    fun next(a: Alarm): Instant = Scheduler.next(a, place, Instant.ofEpochMilli(now), ZoneId.systemDefault())
}

/** Something the phone must allow for the alarm to be dependable. */
enum class Need {
    NOTIFICATIONS, EXACT, FULL_SCREEN, BATTERY;

    companion object {
        fun missing(c: Context) = entries.filter { n ->
            when (n) {
                NOTIFICATIONS -> !c.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
                EXACT -> !Scheduler.canBeExact(c)
                FULL_SCREEN -> Build.VERSION.SDK_INT >= 34 && !c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
                BATTERY -> !c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var state: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        state = AppState(applicationContext)
        setContent {
            val dark = when (state.theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            AppTheme(state.arabic, dark) { App(state) { light ->
                WindowCompat.getInsetsController(window, window.decorView).run {
                    isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = !dark
                }
            } }
        }
    }

    override fun onResume() {
        super.onResume()
        Scheduler.sync(this)
        state.reload()
        RingSound.restoreVolume(this, state.store) // after a preview that was cut short
        val r = state.store.ringing
        if (r != null && System.currentTimeMillis() - r.since < RingService.MAX_MS) {
            startActivity(Intent(this, RingActivity::class.java))
        }
    }
}

@Composable
private fun App(s: AppState, lightBars: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val tr = LocalTr.current
    var screen by remember { mutableStateOf(Screen.HOME) }
    var draft by remember { mutableStateOf<Alarm?>(null) }
    val d = draft

    LaunchedEffect(Unit) { while (true) { delay(15_000); s.now = System.currentTimeMillis() } }
    val headHour = if (screen == Screen.EDIT && d != null) (if (d.fajr) s.next(d).atZone(ZoneId.systemDefault()).hour else d.hour) else null
    LaunchedEffect(headHour, p.dark, screen) { if (screen != Screen.PRACTICE) lightBars(if (headHour != null) sky(headHour).second == Navy else !p.dark) }

    fun home() { screen = Screen.HOME; draft = null }
    BackHandler(screen != Screen.HOME) {
        if (screen == Screen.TEST_TONE || screen == Screen.TEST_GENTLE || screen == Screen.PRACTICE) screen = Screen.TEST
        else if (d != null && (screen == Screen.PLACE || screen == Screen.TONES || screen == Screen.GENTLE)) screen = Screen.EDIT else home()
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        when {
            screen == Screen.SETTINGS -> SettingsScreen(s, { screen = Screen.PLACE }, { screen = Screen.TEST }, ::home)
            screen == Screen.TEST -> TestScreen(s, { screen = Screen.TEST_TONE }, { screen = Screen.TEST_GENTLE }, { screen = Screen.PRACTICE }, ::home)
            screen == Screen.TEST_TONE -> TonesScreen(s, s.test.alarm, { s.saveTest(s.test.copy(alarm = it)) }) { screen = Screen.TEST }
            screen == Screen.PRACTICE -> Practice(s) { screen = Screen.TEST }
            screen == Screen.PLACE -> PlaceScreen(s, d?.takeIf { it.fajr }?.before ?: 10) { if (d != null) screen = Screen.EDIT else screen = Screen.SETTINGS }
            screen == Screen.TEST_GENTLE -> TonesScreen(s, s.test.alarm, { s.saveTest(s.test.copy(alarm = it)) }, true) { screen = Screen.TEST }
            screen == Screen.TONES && d != null -> TonesScreen(s, d, { draft = it }) { screen = Screen.EDIT }
            screen == Screen.GENTLE && d != null -> TonesScreen(s, d, { draft = it }, true) { screen = Screen.EDIT }
            screen == Screen.EDIT && d != null -> EditScreen(
                s, d, { draft = it }, onPlace = { screen = Screen.PLACE }, onTones = { screen = Screen.TONES }, onGentle = { screen = Screen.GENTLE }, onCancel = ::home,
                onDelete = { if (d.id != 0) s.delete(d); home() },
                onSave = { s.save(d.copy(id = if (d.id == 0) s.store.newId() else d.id, on = true, name = d.name.trim())); home() },
            )
            else -> HomeScreen(
                s, onSettings = { screen = Screen.SETTINGS }, onTest = { screen = Screen.TEST },
                onAdd = {
                    draft = Alarm(0, if (s.alarms.none { it.fajr }) tr("الفجر", "Fajr") else "", fajr = s.alarms.none { it.fajr }, days = if (s.alarms.none { it.fajr }) ALL_DAYS else emptySet())
                    screen = Screen.EDIT
                },
                onOpen = { draft = it; screen = Screen.EDIT },
            )
        }
    }
}

@Composable
private fun HomeScreen(s: AppState, onSettings: () -> Unit, onTest: () -> Unit, onAdd: () -> Unit, onOpen: (Alarm) -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    val c = LocalContext.current
    var doomed by remember { mutableStateOf<Alarm?>(null) }
    doomed?.let { a -> DeleteSheet(a.name.ifBlank { tr.clock(s.next(a)) }, { doomed = null }) { doomed = null; s.delete(a) } }
    // One snapshot: the list below is composed later, when s.alarms may already have changed.
    val alarms = s.alarms
    val times = alarms.associate { it.id to s.next(it) }
    val next = alarms.filter { it.on }.minOfOrNull { times.getValue(it.id) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            T(tr("منبهاتي", "My alarms"), 18.sp, Modifier.weight(1f), FontWeight.Bold)
            RoundIcon(if (p.dark) R.drawable.ic_sun else R.drawable.ic_moon, if (p.dark) tr("الوضع الفاتح", "Light mode") else tr("الوضع الغامق", "Dark mode")) {
                s.theme = if (p.dark) "light" else "dark"; s.store.theme = s.theme
            }
            RoundIcon(R.drawable.ic_gear, tr("الإعدادات", "Settings"), onClick = onSettings)
        }
        T(
            if (next == null) tr("مفيش منبه شغال\nشغّل واحد أو ضيف جديد", "No alarm is on\nTurn one on or add one")
            else tr("هتصحى بعد\n", "Waking you in\n") + tr.left(next.toEpochMilli() - s.now),
            if (next == null) 23.sp else 27.sp, Modifier.padding(top = 10.dp, bottom = 18.dp), FontWeight.Bold, lineHeight = 39.sp,
        )
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (s.missing.isNotEmpty()) item("needs") { NeedsCard(s) }
            items(alarms.sortedBy { times.getValue(it.id).atZone(ZoneId.systemDefault()).toLocalTime() }, { it.id }) { a ->
                AlarmCard(a, times.getValue(a.id), { onOpen(a) }, { doomed = a }) { on -> s.save(a.copy(on = on)) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
            BigButton(tr("منبه جديد", "New alarm"), Modifier.weight(1f), onClick = onAdd)
            BigButton(tr("اختبار", "Test"), bg = p.surface, fg = p.ink, size = 15.sp, onClick = onTest)
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun AlarmCard(a: Alarm, at: Instant, onOpen: () -> Unit, onHold: () -> Unit, onToggle: (Boolean) -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    val t = at.atZone(ZoneId.systemDefault())
    val (bg, fg) = if (a.on) sky(t.hour) else p.surface to p.muted
    val name = a.name.ifBlank { tr("منبه", "Alarm") }
    val detail = tr.days(a.days) + if (a.fajr) tr("، قبله بـ ", ", ") + tr.minutes(a.before) + tr("", " before") else ""
    Row(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(28.dp)).background(bg).combinedClickable(role = Role.Button, onLongClickLabel = tr("امسح المنبه", "Delete alarm"), onLongClick = onHold, onClick = onOpen).padding(start = 22.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row {
                T(tr.clock(t.hour, t.minute), 42.sp, Modifier.alignByBaseline(), FontWeight.Bold, fg, lineHeight = 50.sp)
                Spacer(Modifier.width(8.dp))
                T(tr.half(t.hour), 17.sp, Modifier.alignByBaseline(), color = fg)
            }
            T(name + tr("، ", ", ") + detail, 14.sp, color = fg, lines = 1)
        }
        SunSwitch(a.on, tr("تشغيل ", "Turn on ") + name, onToggle)
    }
}

@Composable
private fun NeedsCard(s: AppState) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(p.surface).padding(20.dp), Arrangement.spacedBy(12.dp)) {
        Heading(tr("عشان المنبه مايفوتكش، اسمح بدول", "Allow these so no alarm is missed"))
        s.missing.forEach { NeedRow(it) { s.reload() } }
    }
}

@SuppressLint("BatteryLife")
@Composable
private fun NeedRow(n: Need, done: () -> Unit) {
    val tr = LocalTr.current
    val c = LocalContext.current
    val app = Uri.parse("package:${c.packageName}")
    fun open(vararg tries: Intent) { for (i in tries) if (runCatching { c.startActivity(i) }.isSuccess) return }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        done()
        if (!ok) open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
    }
    val text = when (n) {
        Need.NOTIFICATIONS -> tr("الإشعارات، عشان المنبه يظهر", "Notifications, to show the alarm")
        Need.EXACT -> tr("المنبهات، عشان يرن في ميعاده", "Alarms, to ring on time")
        Need.FULL_SCREEN -> tr("ملء الشاشة، عشان يفتح والموبايل مقفول", "Full screen, to open on a locked phone")
        Need.BATTERY -> tr("البطارية من غير قيود", "Unrestricted battery")
    }
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(text, 14.sp, Modifier.weight(1f).padding(end = 10.dp))
        BigButton(tr("اسمح", "Allow"), height = 46.dp, size = 14.sp) {
            when (n) {
                Need.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName), details)
                Need.EXACT -> open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app), details)
                Need.FULL_SCREEN -> open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app), details)
                Need.BATTERY -> open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), details)
            }
        }
    }
}

@Composable
private fun EditScreen(
    s: AppState, d: Alarm, set: (Alarm) -> Unit, onPlace: () -> Unit, onTones: () -> Unit, onGentle: () -> Unit,
    onCancel: () -> Unit, onDelete: () -> Unit, onSave: () -> Unit,
) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    val at = s.next(d).atZone(ZoneId.systemDefault())
    val (bg, fg) = sky(if (d.fajr) at.hour else d.hour)
    var typing by remember { mutableStateOf<TimeEntry?>(null) }
    var typed by remember { mutableIntStateOf(0) }
    typing?.let { e -> TimePad(e, { typing = it }, { typing = null }) { typing = null; typed++; set(d.copy(hour = e.hour, minute = e.minute)) } }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp)).background(bg).statusBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(tr("إلغاء", "Cancel"), fg, Alignment.CenterStart, onCancel)
                Box(Modifier.weight(1f), Alignment.Center) {
                    if (d.name.isEmpty()) T(tr("اكتب اسم المنبه", "Name this alarm"), 16.sp, Modifier.alpha(.75f), color = fg)
                    BasicTextField(
                        d.name, { set(d.copy(name = it.take(30))) }, Modifier.fillMaxWidth().semantics { contentDescription = tr("اسم المنبه", "Alarm name") }, singleLine = true,
                        textStyle = LocalTextStyle.current.copy(color = fg, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                        cursorBrush = SolidColor(fg),
                    )
                }
                if (d.id != 0) TextButton(tr("حذف", "Delete"), fg, Alignment.CenterEnd, onDelete) else Spacer(Modifier.width(64.dp))
            }
            Segments(listOf(tr("ساعة محددة", "Set time"), tr("قبل الفجر", "Before Fajr")), if (d.fajr) 1 else 0, Navy.copy(alpha = .18f), Color.White, Navy, fg) {
                set(d.copy(fajr = it == 1, name = if (it == 1 && d.name.isBlank()) tr("الفجر", "Fajr") else d.name))
            }
            Box(Modifier.fillMaxWidth().height(170.dp), Alignment.Center) {
                if (d.fajr) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row {
                        T(tr.clock(at.hour, at.minute), 56.sp, Modifier.alignByBaseline(), FontWeight.Bold, fg, lineHeight = 66.sp)
                        Spacer(Modifier.width(10.dp))
                        T(tr.half(at.hour), 20.sp, Modifier.alignByBaseline(), color = fg)
                    }
                    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides fg) {
                        Stepper(
                            if (d.before == 0) tr("مع أذان الفجر", "At Fajr") else tr("قبل الفجر بـ ${tr.minutes(d.before)}", "${tr.minutes(d.before)} before"),
                            180.dp, tr("قلّل دقيقة", "One minute less"), tr("زوّد دقيقة", "One minute more"), Color.White, Navy,
                        ) { set(d.copy(before = (d.before + it).coerceIn(0, 90))) }
                    }
                    val fajr = tr.clock(at.toInstant().plusSeconds(d.before * 60L))
                    Box(Modifier.height(46.dp).clickable(role = Role.Button, onClick = onPlace).padding(horizontal = 10.dp), Alignment.Center) {
                        androidx.compose.material3.Text(
                            tr("الفجر $fajr في ${placeName(s.place, tr)}، غيّر المكان", "Fajr $fajr in ${placeName(s.place, tr)}, change place"),
                            color = fg, fontSize = 14.sp, textDecoration = TextDecoration.Underline, maxLines = 1,
                        )
                    }
                } else CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        key(typed) { Wheel((1..12).map { tr.digits(it) }, (d.hour + 11) % 12, fg, tr("الساعة", "Hour"), { typing = TimeEntry(d.hour, d.minute) }) { set(d.copy(hour = (it + 1) % 12 + if (d.hour >= 12) 12 else 0)) } }
                        T(":", 48.sp, weight = FontWeight.Bold, color = fg)
                        key(typed) { Wheel((0..59).map { tr.two(it) }, d.minute, fg, tr("الدقيقة", "Minute"), { typing = TimeEntry(d.hour, d.minute, true) }) { set(d.copy(minute = it)) } }
                        Box(Modifier.size(60.dp).clip(CircleShape).background(Navy).clickable(role = Role.Button) { set(d.copy(hour = (d.hour + 12) % 24)) }, Alignment.Center) {
                            T(tr.half(d.hour), 19.sp, weight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HeadingRow(tr("أيام التكرار", "Repeat"), tr.days(d.days))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) {
                    Tr.WEEK.forEach { n ->
                        val on = n in d.days
                        Box(
                            Modifier.weight(1f).height(46.dp).clip(CircleShape).background(if (on) p.pick else p.surface)
                                .selectable(on, role = Role.Checkbox) { set(d.copy(days = if (on) d.days - n else d.days + n)) }
                                .semantics { contentDescription = tr.day(n) },
                            Alignment.Center,
                        ) { T(tr.dayLetter(n), 16.sp, weight = FontWeight.Bold, color = if (on) p.onPick else p.ink) }
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    listOf(tr("مرة واحدة", "Once") to emptySet(), tr("كل يوم", "Every day") to ALL_DAYS, tr("أيام الشغل", "Workdays") to WORK_DAYS)
                        .forEach { (label, v) -> Option(label, d.days == v) { set(d.copy(days = v)) } }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HeadingRow(
                    tr("مستوى اللغز", "Puzzle level"),
                    listOf(tr("لغز واحد", "One puzzle"), tr("لغزين ورا بعض", "Two in a row"), tr("٣ ألغاز ورا بعض", "Three in a row"))[d.level],
                )
                Segments(listOf(0, 1, 2).map(tr::level), d.level) { set(d.copy(level = it)) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Heading(tr("يرن تاني بعد الحل", "Ring again after solving"))
                        T(tr("مرة واحدة، بلغز بسيط", "Once, with an easy puzzle"), 13.sp, color = p.muted)
                    }
                    FlatSwitch(d.again, tr("يرن تاني بعد الحل", "Ring again after solving")) { set(d.copy(again = it)) }
                }
                if (d.again) Row(verticalAlignment = Alignment.CenterVertically) {
                    T(tr("بعد", "After"), 15.sp, Modifier.weight(1f))
                    Stepper(tr.minutes(d.againMinutes), 92.dp, tr("قلّل دقيقة", "One minute less"), tr("زوّد دقيقة", "One minute more")) {
                        set(d.copy(againMinutes = (d.againMinutes + it).coerceIn(1, 30)))
                    }
                }
            }
            SoundSection(s, d, set, onTones, onGentle)
        }
        BigButton(tr("احفظ المنبه", "Save alarm"), Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 14.dp), onClick = onSave)
    }
}

@Composable
private fun HeadingRow(title: String, note: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Heading(title)
    T(note, 13.sp, Modifier.weight(1f), color = LocalPalette.current.muted, align = TextAlign.End, lines = 1)
}

@Composable
private fun TextButton(text: String, color: Color, align: Alignment, onClick: () -> Unit) =
    Box(Modifier.widthIn(min = 64.dp).height(48.dp).clickable(role = Role.Button, onClick = onClick), align) { T(text, 15.sp, color = color) }

/** The time as big numbers over a number pad. */
@Composable
private fun TimePad(e: TimeEntry, set: (TimeEntry) -> Unit, onCancel: () -> Unit, onDone: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    Sheet(onCancel) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                @Composable fun part(minute: Boolean) {
                    val on = e.onMinute == minute
                    val text = if (on && e.typed.isNotEmpty()) tr.digits(e.typed) else if (minute) tr.two(e.minute) else tr.digits(tr.hour12(e.hour))
                    Box(
                        Modifier.size(92.dp, 76.dp).clip(RoundedCornerShape(22.dp)).background(if (on) p.pick else p.surface)
                            .selectable(on, role = Role.Tab) { set(e.select(minute)) }.semantics { contentDescription = if (minute) tr("الدقيقة", "Minute") else tr("الساعة", "Hour") },
                        Alignment.Center,
                    ) { T(text, 40.sp, weight = FontWeight.Bold, color = if (on) p.onPick else p.ink, lineHeight = 48.sp, lines = 1) }
                }
                part(false)
                T(":", 36.sp, weight = FontWeight.Bold)
                part(true)
                BigButton(tr.half(e.hour), Modifier.width(66.dp), p.surface, p.ink, 76.dp, 17.sp) { set(e.flip()) }
            }
            listOf("123", "456", "789", "<0>").forEach { row ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    row.forEach { k ->
                        val main = k == '>'
                        Box(
                            Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(20.dp)).background(if (main) Sun else p.surface)
                                .clickable(role = Role.Button) { when (k) { '<' -> set(e.delete()); '>' -> onDone(); else -> set(e.digit(k - '0')) } },
                            Alignment.Center,
                        ) { T(when (k) { '<' -> tr("مسح", "Delete"); '>' -> tr("تمام", "Done"); else -> tr.digits(k) }, if (k.isDigit()) 25.sp else 16.sp, weight = FontWeight.Bold, color = if (main) Navy else p.ink) }
                    }
                }
            }
        }
    }
}

/** A dialog in the app's look. */
@Composable
private fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val text = LocalTextStyle.current
    Dialog(onClose) {
        CompositionLocalProvider(LocalDensity provides density, LocalLayoutDirection provides dir, LocalTextStyle provides text, androidx.compose.material3.LocalContentColor provides p.ink) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(p.bg).padding(20.dp), Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

@Composable
private fun DeleteSheet(name: String, onClose: () -> Unit, onDelete: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    Sheet(onClose) {
        T(tr("تمسح منبه $name؟", "Delete the alarm $name?"), 20.sp, weight = FontWeight.Bold)
        T(tr("مش هيرن تاني، ومش هتقدر ترجعه.", "It will not ring again, and cannot be brought back."), 14.sp, color = p.muted)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
            BigButton(tr("امسح", "Delete"), Modifier.weight(1f), p.pick, p.onPick, 52.dp, 16.sp, onDelete)
            BigButton(tr("إلغاء", "Cancel"), Modifier.weight(1f), p.surface, p.ink, 52.dp, 16.sp, onClose)
        }
    }
}

/** An endless wheel; the middle row is the value, and a tap on it types the value instead. */
@Composable
private fun Wheel(values: List<String>, value: Int, color: Color, label: String, onType: () -> Unit, row: Dp = 56.dp, onChange: (Int) -> Unit) {
    val n = values.size
    val state = rememberLazyListState(remember { n * 500 + value - 1 })
    val scope = rememberCoroutineScope()
    val change by rememberUpdatedState(onChange)
    val center by remember { derivedStateOf { state.firstVisibleItemIndex + 1 + if (state.firstVisibleItemScrollOffset > state.layoutInfo.viewportSize.height / 6) 1 else 0 } }
    LaunchedEffect(state) { snapshotFlow { center }.collect { change(it.mod(n)) } }
    LazyColumn(
        Modifier.width(100.dp).height(row * 3).semantics { contentDescription = "$label ${values[center.mod(n)]}" },
        state, flingBehavior = rememberSnapFlingBehavior(state), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(n * 1000) { i ->
            val on = i == center
            Box(Modifier.fillMaxWidth().height(row).clickable { if (on) onType() else scope.launch { state.animateScrollToItem(i - 1) } }, Alignment.Center) {
                T(values[i % n], if (on) 54.sp else 24.sp, Modifier.alpha(if (on) 1f else .75f), if (on) FontWeight.Bold else FontWeight.Medium, color, lineHeight = if (on) 56.sp else 30.sp, lines = 1)
            }
        }
    }
}

private fun placeName(p: Place, tr: Tr) = CITIES.getOrNull(p.city)?.let { tr(it.ar, it.en) } ?: tr("مكانك", "your location")

/** A screen with a title, scrolling content and one button at the bottom. */
@Composable
private fun Page(title: String, button: String, onButton: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        T(title, 25.sp, Modifier.padding(top = 14.dp, bottom = 12.dp), FontWeight.Bold)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(20.dp), content = content)
        BigButton(button, Modifier.fillMaxWidth().padding(vertical = 14.dp), onClick = onButton)
    }

@Composable
private fun PlaceScreen(s: AppState, before: Int, onDone: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    val c = LocalContext.current
    var note by remember { mutableStateOf("") }
    fun locate() {
        note = tr("بحدد مكانك…", "Finding your location…")
        findLocation(c) { l ->
            note = if (l == null) tr("ماعرفتش أحدد مكانك. افتح الموقع في الموبايل أو اختار مدينتك.", "Could not find you. Turn on location, or choose your city.") else ""
            if (l != null) s.setPlace2(s.place.copy(city = -1, lat = l.first, lng = l.second))
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) locate() else note = tr("من غير إذن الموقع، اختار مدينتك من القايمة.", "Without the location permission, choose your city.")
    }
    Page(tr("ميعاد الفجر", "Fajr time"), tr("تمام", "Done"), onDone) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(tr("الأيام الجاية", "Coming days"))
            Row {
                T(tr("اليوم", "Day"), 13.sp, Modifier.weight(1.3f), color = p.muted)
                T(tr("الفجر", "Fajr"), 13.sp, Modifier.weight(1f), color = p.muted, align = TextAlign.Center)
                T(tr("هتصحى", "Wake"), 13.sp, Modifier.weight(1f), color = p.muted, align = TextAlign.End)
            }
            (1L..4L).forEach { i ->
                val day = LocalDate.now().plusDays(i)
                val f = Fajr.at(day, s.place)
                Row {
                    T(if (i == 1L) tr("بكرة", "Tomorrow") else tr.day(day.dayOfWeek.value % 7), 16.sp, Modifier.weight(1.3f))
                    T(tr.clock(f), 16.sp, Modifier.weight(1f), align = TextAlign.Center)
                    T(tr.clock(f.minusSeconds(before * 60L)), 16.sp, Modifier.weight(1f), FontWeight.Bold, align = TextAlign.End)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Heading(tr("فرق عن مسجدك", "Mosque difference"))
                T(tr("لو الأذان عندك بيختلف", "If your adhan differs"), 13.sp, color = p.muted)
            }
            val a = s.place.adjust
            Stepper(
                if (a == 0) tr("مفيش فرق", "None") else tr(if (a > 0) "بعد " else "قبل ", if (a > 0) "+" else "−") + tr.minutes(kotlin.math.abs(a)),
                96.dp, tr("قدّم دقيقة", "One minute earlier"), tr("أخّر دقيقة", "One minute later"),
            ) { s.setPlace2(s.place.copy(adjust = (a + it).coerceIn(-30, 30))) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(tr("مدينتك", "Your city"))
            Row {
                Option(if (s.place.city < 0) tr("مكانك بالـ GPS", "Your GPS location") else tr("حدّد مكاني بالـ GPS", "Use my GPS location"), s.place.city < 0, 50.dp) {
                    if (ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) locate()
                    else ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
            }
            if (note.isNotEmpty()) T(note, 14.sp)
            CITIES.withIndex().chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    row.forEach { (i, city) ->
                        Option(tr(city.ar, city.en), s.place.city == i, 50.dp) { note = ""; s.setPlace2(Place(i, city.lat, city.lng, s.place.adjust)) }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun findLocation(c: Context, done: (Pair<Double, Double>?) -> Unit) {
    val lm = c.getSystemService(LocationManager::class.java)
    val providers = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
    val last = providers.firstNotNullOfOrNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
    val live = providers.firstOrNull { it != LocationManager.PASSIVE_PROVIDER }
    if (live == null) return done(last?.let { it.latitude to it.longitude })
    runCatching {
        LocationManagerCompat.getCurrentLocation(lm, live, null as android.os.CancellationSignal?, ContextCompat.getMainExecutor(c)) { l ->
            done((l ?: last)?.let { it.latitude to it.longitude })
        }
    }.onFailure { done(last?.let { it.latitude to it.longitude }) }
}

/** Previews an alarm's sounds exactly as loud as they will ring. */
private class Preview(c: Context, private val store: Store, private val scope: CoroutineScope) {
    private val sound = RingSound(c.applicationContext, store)
    private var job: Job? = null
    /** What is playing: a tone key, or [STAGES]. */
    var playing by mutableStateOf<String?>(null)
        private set
    var gentlePart by mutableStateOf(false)
        private set

    private fun run(name: String, block: suspend () -> Unit) {
        job?.cancel()
        if (store.ringing != null) return
        playing = name
        job = scope.launch { block(); stop() }
    }

    fun level(tone: String, percent: Int, ms: Long = 3500) = run(tone) { sound.play(tone, percent.toFloat()); delay(ms) }

    fun stages(a: Alarm) = run(STAGES) {
        val start = System.currentTimeMillis()
        val gentle = a.gentle.isNotEmpty()
        while (true) {
            val e = (System.currentTimeMillis() - start) * TestSetup.SPEED
            if (e > Loudness.full(gentle) + 4000 * TestSetup.SPEED) break
            gentlePart = !sound.ring(a, e, gentle)
            delay(100)
        }
    }

    fun stop() {
        job?.cancel(); job = null
        if (playing != null) { playing = null; sound.stop() }
    }

    companion object { const val STAGES = "stages" }
}

/** Stops by itself when the screen closes or the app goes to the background. */
@Composable
private fun rememberPreview(s: AppState): Preview {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val preview = remember { Preview(c, s.store, scope) }
    val life = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(life) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) preview.stop() }
        life.addObserver(o)
        onDispose { life.removeObserver(o); preview.stop() }
    }
    return preview
}

/** Chooses the alarm's own tone, or with [gentle] the sound of its first minute. */
@Composable
private fun TonesScreen(s: AppState, d: Alarm, set: (Alarm) -> Unit, gentle: Boolean = false, onDone: () -> Unit) {
    val tr = LocalTr.current
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val preview = rememberPreview(s)
    var error by remember { mutableStateOf(false) }
    val picked = if (gentle) d.gentle else d.tone
    fun with(a: Alarm, tone: String, title: String = "") = if (gentle) a.copy(gentle = tone, gentleTitle = title) else a.copy(tone = tone, toneTitle = title)
    fun toggle(tone: String) {
        if (preview.playing == tone) preview.stop()
        else preview.level(tone, if (gentle) Loudness.gentlePercent(d.copy(gentle = tone)).toInt() else maxOf(d.startVolume, 30), 8000)
    }

    val current by rememberUpdatedState(d)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val got = withContext(Dispatchers.IO) { copyTone(c, s.store, current, uri) }
            error = got == null
            if (got != null) set(with(current, got.first, got.second))
        }
    }
    Page(if (gentle) tr("أول دقيقة", "First minute") else tr("النغمة", "Tone"), tr("تمام", "Done"), onDone) {
        T(
            if (gentle) tr("صوت هادي من غير اهتزاز، وبعده تبدأ نغمة المنبه.", "A quiet sound with no vibration, then the alarm tone begins.")
            else tr("بتبدأ هادية وتعلى كل ٣٠ ثانية، حتى لو الموبايل صامت.", "Starts quietly and gets louder every 30 seconds, even on silent."),
            14.sp, color = LocalPalette.current.muted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            (if (gentle) NATURE else TONES).keys.forEach { k -> ToneRow(tr.tone(k), picked == k, preview.playing == k, { set(with(d, k)) }) { toggle(k) } }
            if (picked.startsWith("file:")) ToneRow(if (gentle) tr.gentle(d) else tr.tone(d), true, preview.playing == picked, {}) { toggle(picked) }
            if (gentle) ToneRow(tr("من غير بداية هادية", "No gentle start"), picked.isEmpty(), false, { preview.stop(); set(with(d, "")) }, null)
        }
        BigButton(tr("اختار من ملفاتك", "Choose from your files"), Modifier.fillMaxWidth(), LocalPalette.current.surface, LocalPalette.current.ink, size = 15.sp) { pick.launch(arrayOf("audio/*")) }
        if (error) T(tr("الملف ده مش بيشتغل كنغمة. اختار ملف صوت تاني.", "This file does not play. Choose another audio file."), 14.sp)
    }
}

/** Both sounds of an alarm and how loud they get, heard while setting them. */
@Composable
private fun SoundSection(s: AppState, d: Alarm, set: (Alarm) -> Unit, onTones: () -> Unit, onGentle: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    val preview = rememberPreview(s)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HeadingRow(tr("الصوت", "Sound"), tr("بيعلى كل ٣٠ ثانية", "Louder every 30 seconds"))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.surface).padding(vertical = 6.dp)) {
            SoundRow(tr("أول دقيقة", "First minute"), tr.gentle(d), onGentle)
            SoundRow(tr("النغمة", "Tone"), tr.tone(d), onTones)
            VolumeRow(tr("صوت البداية", "Start volume"), d.startVolume, 1f..60f) {
                set(d.copy(startVolume = it, maxVolume = maxOf(it, d.maxVolume))); preview.level(d.tone, it)
            }
            VolumeRow(tr("أعلى صوت", "Full volume"), d.maxVolume, 40f..100f) {
                set(d.copy(maxVolume = it, startVolume = minOf(it, d.startVolume))); preview.level(d.tone, it)
            }
        }
        val on = preview.playing == Preview.STAGES
        BigButton(
            when {
                !on -> tr("اسمع المراحل كلها في نص دقيقة", "Hear every stage in half a minute")
                preview.gentlePart -> tr("وقّف، دي أول دقيقة", "Stop, this is the first minute")
                else -> tr("وقّف، دي النغمة وهي بتعلى", "Stop, this is the tone rising")
            },
            Modifier.fillMaxWidth(), if (on) p.pick else p.surface, if (on) p.onPick else p.ink, 50.dp, 15.sp,
        ) { if (on) preview.stop() else preview.stages(d) }
    }
}

@Composable
private fun SoundRow(title: String, value: String, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Heading(title)
            T(value, 14.sp, color = LocalPalette.current.muted, lines = 1)
        }
        T(LocalTr.current("غيّر", "Change"), 15.sp, weight = FontWeight.Bold)
    }

@Composable
private fun VolumeRow(title: String, value: Int, range: ClosedFloatingPointRange<Float>, onChange: (Int) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            T(title, 15.sp)
            T(LocalTr.current.percent(value), 15.sp, weight = FontWeight.Bold)
        }
        Slider(
            value.toFloat(), { v -> v.roundToInt().let { if (it != value) onChange(it) } }, Modifier.semantics { contentDescription = title }, valueRange = range,
            colors = SliderDefaults.colors(thumbColor = p.pick, activeTrackColor = p.pick, inactiveTrackColor = p.off),
        )
    }
}

@Composable
private fun ToneRow(name: String, on: Boolean, playing: Boolean, onPick: () -> Unit, onPlay: (() -> Unit)?) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (on) p.pick else p.surface).selectable(on, role = Role.RadioButton, onClick = onPick).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(name, 16.sp, Modifier.weight(1f), FontWeight.Bold, if (on) p.onPick else p.ink, lines = 1)
        if (onPlay == null) Spacer(Modifier.height(48.dp))
        else RoundIcon(if (playing) R.drawable.ic_stop else R.drawable.ic_play, if (playing) tr("وقّف $name", "Stop $name") else tr("اسمع $name", "Play $name"), bg = p.bg, onClick = onPlay)
    }
}

/** Copies the file into the app, so the alarm still works if the original is moved or deleted. */
private fun copyTone(c: Context, store: Store, draft: Alarm, uri: Uri): Pair<String, String>? = runCatching {
    val title = c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?.substringBeforeLast('.') ?: ""
    val tone = "file:" + System.currentTimeMillis()
    val file: File = toneFile(store, tone).apply { parentFile!!.mkdirs() }
    try {
        c.contentResolver.openInputStream(uri)!!.use { i -> file.outputStream().use { i.copyTo(it) } }
        MediaPlayer().run { try { setDataSource(file.path); prepare() } finally { release() } }
    } catch (e: Exception) { file.delete(); throw e }
    // Drop copies that no alarm uses any more.
    val used = (store.alarms + store.test.alarm + draft).flatMap { listOf(it.tone, it.gentle) } + tone
    file.parentFile!!.listFiles()?.filter { "file:${it.name}" !in used }?.forEach { it.delete() }
    tone to title
}.getOrNull()

@Composable
private fun SettingsScreen(s: AppState, onPlace: () -> Unit, onTest: () -> Unit, onDone: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    val c = LocalContext.current
    Page(tr("الإعدادات", "Settings"), tr("تمام", "Done"), onDone) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(tr("اللغة", "Language"))
            Segments(listOf("العربية", "English"), if (s.arabic) 0 else 1) { s.arabic = it == 0; s.store.arabic = s.arabic }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(tr("الشكل", "Appearance"))
            val keys = listOf("system", "light", "dark")
            Segments(listOf(tr("زي الموبايل", "As phone"), tr("فاتح", "Light"), tr("غامق", "Dark")), keys.indexOf(s.theme)) { s.theme = keys[it]; s.store.theme = s.theme }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.surface).clickable(role = Role.Button, onClick = onPlace).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Heading(tr("ميعاد الفجر", "Fajr time"))
                T(tr("محسوب في ", "Calculated for ") + placeName(s.place, tr), 14.sp, color = p.muted)
            }
            T(tr("غيّر", "Change"), 15.sp, weight = FontWeight.Bold)
        }
        BigButton(tr("افتح وضع الاختبار", "Open test mode"), Modifier.fillMaxWidth(), p.surface, p.ink, 50.dp, 15.sp, onTest)
        if (s.missing.isNotEmpty()) NeedsCard(s)
        else T(tr("كل الأذونات اللي المنبه محتاجها شغالة.", "Everything the alarm needs is allowed."), 14.sp, color = p.muted)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(tr("خلي الموبايل مايقفلش التطبيق", "Keep the phone from closing the app"))
            KeepAliveStep(tr("خلي البطارية غير مقيّدة", "Set battery to unrestricted"), Need.BATTERY !in s.missing, null) { PhoneSettings.battery(c) }
            PhoneSettings.sleepStep(tr)?.let { step ->
                var done by remember { mutableStateOf(s.store.sleepListDone) }
                KeepAliveStep(step.title, done, step.path, { done = !done; s.store.sleepListDone = done }) { step.open(c) }
            }
            T(tr("ماتعملش \"فرض الإيقاف\" للتطبيق، لأنه بيلغي كل المنبهات لحد ما تفتحه تاني.", "Do not force stop the app: that cancels every alarm until you open it again."), 13.sp, color = p.muted)
        }
        T(tr("صوت موج البحر تسجيل Luftrum من Freesound برخصة CC BY 4.0، بعد القص.", "Sea waves recorded by Luftrum on Freesound, CC BY 4.0, trimmed."), 12.sp, color = p.muted)
        val version = remember { c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty() }
        T(tr("صحّيني، النسخة ", "Sa7eny, version ") + tr.digits(version), 14.sp, Modifier.fillMaxWidth(), FontWeight.Bold, align = TextAlign.Center)
    }
}

/** One phone setting: opens it, and shows whether it is done. [onMark] is there when only the person can tell. */
@Composable
private fun KeepAliveStep(title: String, done: Boolean, path: String?, onMark: (() -> Unit)? = null, onOpen: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.surface).padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T((if (done) "✓ " else "") + title, 15.sp, Modifier.weight(1f).padding(end = 8.dp), FontWeight.Bold)
            BigButton(tr("افتح", "Open"), bg = if (done) p.bg else Sun, fg = if (done) p.ink else Navy, height = 46.dp, size = 14.sp, onClick = onOpen)
        }
        if (path != null) T(path, 13.sp, Modifier.padding(end = 8.dp), color = p.muted)
        if (onMark != null) Box(Modifier.height(44.dp).clickable(role = Role.Button, onClick = onMark), Alignment.CenterStart) {
            T(if (done) tr("لسه ماعملتهاش", "Not done yet") else tr("عملتها، علّم عليها", "Done, mark it"), 14.sp, weight = FontWeight.Bold)
        }
    }
}

/** Try every part of the alarm without the noise. Nothing here changes a real alarm. */
@Composable
private fun TestScreen(s: AppState, onTone: () -> Unit, onGentle: () -> Unit, onPractice: () -> Unit, onDone: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    val c = LocalContext.current
    val t = s.test
    val a = t.alarm
    Page(tr("وضع الاختبار", "Test mode"), tr("تمام", "Done"), onDone) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(tr("اللغز", "Puzzle"))
            val kinds = listOf("") + PuzzleKind.entries.map { it.name }
            Segments(listOf(tr("عشوائي", "Any"), tr("حساب", "Math"), tr("مربعات", "Squares"), tr("ترتيب", "Order")), kinds.indexOf(t.kind)) { s.saveTest(t.copy(kind = kinds[it])) }
            Segments(listOf(0, 1, 2).map(tr::level), a.level) { s.saveTest(t.copy(alarm = a.copy(level = it))) }
            BigButton(tr("جرّب اللغز من غير صوت", "Try the puzzle silently"), Modifier.fillMaxWidth(), height = 54.dp, size = 16.sp, onClick = onPractice)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(tr("صوت الاختبار", "Test volume"))
            Segments(listOf(tr("ثابت", "Fixed"), tr("المراحل بسرعة", "Fast stages"), tr("زي الحقيقي", "As real")), when (t.volume) { TestSetup.FAST -> 1; TestSetup.REAL -> 2; else -> 0 }) {
                s.saveTest(t.copy(volume = listOf(20, TestSetup.FAST, TestSetup.REAL)[it]))
            }
            if (t.volume < 0) T(
                if (t.volume == TestSetup.FAST) tr("الدقيقة الهادية والنغمة لحد أعلى صوت، كله في نص دقيقة.", "The gentle minute and the tone up to full volume, in half a minute.")
                else tr("دقيقة هادية، وبعدها النغمة تعلى كل ٣٠ ثانية ومعاها اهتزاز.", "A gentle minute, then the tone rises every 30 seconds and vibrates."),
                13.sp, color = p.muted,
            )
            else {
                val label = if (t.volume == 0) tr("صامت", "Silent") else tr("${tr.digits(t.volume)}٪", "${t.volume}%")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Slider(
                        t.volume.toFloat(), { v -> s.test = t.copy(volume = v.roundToInt()) }, Modifier.weight(1f).semantics { contentDescription = tr("صوت الاختبار", "Test volume") },
                        valueRange = 0f..100f, onValueChangeFinished = { s.saveTest(s.test) },
                        colors = SliderDefaults.colors(thumbColor = p.pick, activeTrackColor = p.pick, inactiveTrackColor = p.off),
                    )
                    T(label, 15.sp, Modifier.width(56.dp), FontWeight.Bold, align = TextAlign.Center)
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.surface).padding(vertical = 6.dp)) {
                if (t.volume < 0) SoundRow(tr("أول دقيقة", "First minute"), tr.gentle(a), onGentle)
                SoundRow(tr("النغمة", "Tone"), tr.tone(a), onTone)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Heading(tr("جرّب الرنة التانية", "Try the second ring"))
                    T(tr("بعد ٢٠ ثانية من الحل", "20 seconds after solving"), 13.sp, color = p.muted)
                }
                FlatSwitch(a.again, tr("جرّب الرنة التانية", "Try the second ring")) { s.saveTest(t.copy(alarm = a.copy(again = it))) }
            }
            BigButton(tr("رن دلوقتي", "Ring now"), Modifier.fillMaxWidth(), height = 54.dp, size = 16.sp) { Scheduler.trialNow(c) }
            BigButton(tr("رن بعد ١٠ ثواني والشاشة مقفولة", "Ring in 10 seconds, screen locked"), Modifier.fillMaxWidth(), p.surface, p.ink, 54.dp, 15.sp) {
                Scheduler.trialIn(c, 10_000)
                Toast.makeText(c, tr("اقفل الشاشة دلوقتي", "Lock the screen now"), Toast.LENGTH_LONG).show()
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading(tr("المنبهات المتسجلة على الموبايل", "Alarms set on this phone"))
            val set = s.alarms.filter { it.on }.map { it to s.store.dueAt(it.id) }.filter { it.second > 0 }.sortedBy { it.second }
            if (set.isEmpty()) T(tr("مفيش منبه شغال دلوقتي.", "No alarm is on."), 14.sp, color = p.muted)
            set.forEach { (alarm, due) ->
                val at = Instant.ofEpochMilli(due)
                Row {
                    T(alarm.name.ifBlank { tr("منبه", "Alarm") }, 15.sp, Modifier.weight(1f), lines = 1)
                    val z = at.atZone(ZoneId.systemDefault())
                    T(tr.day(z.dayOfWeek.value % 7) + " " + tr.clock(at) + " " + tr.half(z.hour), 15.sp, weight = FontWeight.Bold)
                }
            }
        }
    }
}

/** One puzzle after another, with no ring behind it. */
@Composable
private fun Practice(s: AppState, onStop: () -> Unit) {
    val tr = LocalTr.current
    val c = LocalContext.current
    fun new(): Puzzle {
        val kind = PuzzleKind.entries.find { it.name == s.test.kind } ?: Puzzles.pick(s.store.lastPuzzle)
        s.store.lastPuzzle = kind.name
        return Puzzles.make(kind, s.test.alarm.level)
    }
    var puzzle by remember { mutableStateOf(new()) }
    key(puzzle) {
        PuzzleScreen(puzzle, { puzzle = new() }, onStop) {
            Toast.makeText(c, tr("اتحل صح", "Solved"), Toast.LENGTH_SHORT).show()
            onStop()
        }
    }
}
