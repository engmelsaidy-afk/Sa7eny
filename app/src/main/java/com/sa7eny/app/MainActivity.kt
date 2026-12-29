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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

private enum class Screen { HOME, EDIT, PLACE, TONES, SETTINGS, TEST, TEST_TONE, PRACTICE }

/** What the screens show; reloaded from [Store] whenever the app comes back. */
class AppState(private val c: Context) {
    val store = Store(c)
    var alarms by mutableStateOf(store.alarms)
    var place by mutableStateOf(store.place)
    var arabic by mutableStateOf(store.arabic)
    var theme by mutableStateOf(store.theme)
    var startVolume by mutableStateOf(store.startVolume)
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
        if (screen == Screen.TEST_TONE || screen == Screen.PRACTICE) screen = Screen.TEST
        else if (d != null && (screen == Screen.PLACE || screen == Screen.TONES)) screen = Screen.EDIT else home()
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        when {
            screen == Screen.SETTINGS -> SettingsScreen(s, { screen = Screen.PLACE }, { screen = Screen.TEST }, ::home)
            screen == Screen.TEST -> TestScreen(s, { screen = Screen.TEST_TONE }, { screen = Screen.PRACTICE }, ::home)
            screen == Screen.TEST_TONE -> TonesScreen(s, s.test.alarm, { s.saveTest(s.test.copy(alarm = it)) }) { screen = Screen.TEST }
            screen == Screen.PRACTICE -> Practice(s) { screen = Screen.TEST }
            screen == Screen.PLACE -> PlaceScreen(s, d?.takeIf { it.fajr }?.before ?: 10) { if (d != null) screen = Screen.EDIT else screen = Screen.SETTINGS }
            screen == Screen.TONES && d != null -> TonesScreen(s, d, { draft = it }) { screen = Screen.EDIT }
            screen == Screen.EDIT && d != null -> EditScreen(
                s, d, { draft = it }, onPlace = { screen = Screen.PLACE }, onTones = { screen = Screen.TONES }, onCancel = ::home,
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
                AlarmCard(a, times.getValue(a.id), { onOpen(a) }) { on -> s.save(a.copy(on = on)) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
            BigButton(tr("منبه جديد", "New alarm"), Modifier.weight(1f), onClick = onAdd)
            BigButton(tr("اختبار", "Test"), bg = p.surface, fg = p.ink, size = 15.sp, onClick = onTest)
        }
    }
}

@Composable
private fun AlarmCard(a: Alarm, at: Instant, onOpen: () -> Unit, onToggle: (Boolean) -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    val t = at.atZone(ZoneId.systemDefault())
    val (bg, fg) = if (a.on) sky(t.hour) else p.surface to p.muted
    val name = a.name.ifBlank { tr("منبه", "Alarm") }
    val detail = tr.days(a.days) + if (a.fajr) tr("، قبله بـ ", ", ") + tr.minutes(a.before) + tr("", " before") else ""
    Row(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(28.dp)).background(bg).clickable(role = Role.Button, onClick = onOpen).padding(start = 22.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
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
    s: AppState, d: Alarm, set: (Alarm) -> Unit, onPlace: () -> Unit, onTones: () -> Unit,
    onCancel: () -> Unit, onDelete: () -> Unit, onSave: () -> Unit,
) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    val at = s.next(d).atZone(ZoneId.systemDefault())
    val (bg, fg) = sky(if (d.fajr) at.hour else d.hour)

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
                        Wheel((1..12).map { tr.digits(it) }, (d.hour + 11) % 12, fg, tr("الساعة", "Hour")) { set(d.copy(hour = (it + 1) % 12 + if (d.hour >= 12) 12 else 0)) }
                        T(":", 48.sp, weight = FontWeight.Bold, color = fg)
                        Wheel((0..59).map { tr.two(it) }, d.minute, fg, tr("الدقيقة", "Minute")) { set(d.copy(minute = it)) }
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
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.surface).clickable(role = Role.Button, onClick = onTones).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Heading(tr("النغمة", "Tone"))
                    T(tr.tone(d), 14.sp, color = p.muted, lines = 1)
                }
                T(tr("غيّر", "Change"), 15.sp, weight = FontWeight.Bold)
            }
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

/** An endless wheel; the middle row is the value. */
@Composable
private fun Wheel(values: List<String>, value: Int, color: Color, label: String, row: Dp = 56.dp, onChange: (Int) -> Unit) {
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
            Box(Modifier.fillMaxWidth().height(row).clickable { scope.launch { state.animateScrollToItem(i - 1) } }, Alignment.Center) {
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

@Composable
private fun TonesScreen(s: AppState, d: Alarm, set: (Alarm) -> Unit, onDone: () -> Unit) {
    val tr = LocalTr.current
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    fun stop() { runCatching { player[0]?.release() }; player[0] = null; playing = null }
    fun play(tone: String) {
        stop()
        player[0] = runCatching { tonePlayer(c, s.store, tone).apply { start() } }.getOrNull()
        playing = tone
    }
    DisposableEffect(Unit) { onDispose { stop() } }
    LaunchedEffect(playing) { if (playing != null) { delay(6000); stop() } }

    val current by rememberUpdatedState(d)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val got = withContext(Dispatchers.IO) { copyTone(c, s.store, uri) }
            error = got == null
            if (got != null) { set(current.copy(tone = got.first, toneTitle = got.second)); play(got.first) }
        }
    }
    Page(tr("النغمة", "Tone"), tr("تمام", "Done"), onDone) {
        T(tr("بيبدأ بصوت مقبول ويعلى كل ٣٠ ثانية لحد أعلى صوت، حتى لو الموبايل صامت.", "Starts bearable and gets louder every 30 seconds up to full volume, even on silent."), 14.sp, color = LocalPalette.current.muted)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TONES.keys.forEach { k -> ToneRow(tr.tone(k), d.tone == k, playing == k, { set(d.copy(tone = k)) }) { if (playing == k) stop() else play(k) } }
            if (d.tone.startsWith("file:")) ToneRow(tr.tone(d), true, playing == d.tone, {}) { if (playing == d.tone) stop() else play(d.tone) }
        }
        BigButton(tr("اختار من ملفاتك", "Choose from your files"), Modifier.fillMaxWidth(), LocalPalette.current.surface, LocalPalette.current.ink, size = 15.sp) { pick.launch(arrayOf("audio/*")) }
        if (error) T(tr("الملف ده مش بيشتغل كنغمة. اختار ملف صوت تاني.", "This file does not play. Choose another audio file."), 14.sp)
    }
}

@Composable
private fun ToneRow(name: String, on: Boolean, playing: Boolean, onPick: () -> Unit, onPlay: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (on) p.pick else p.surface).selectable(on, role = Role.RadioButton, onClick = onPick).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(name, 16.sp, Modifier.weight(1f), FontWeight.Bold, if (on) p.onPick else p.ink, lines = 1)
        RoundIcon(if (playing) R.drawable.ic_stop else R.drawable.ic_play, if (playing) tr("وقّف $name", "Stop $name") else tr("اسمع $name", "Play $name"), bg = p.bg, onClick = onPlay)
    }
}

/** Copies the file into the app, so the alarm still works if the original is moved or deleted. */
private fun copyTone(c: Context, store: Store, uri: Uri): Pair<String, String>? = runCatching {
    val title = c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?.substringBeforeLast('.') ?: ""
    val tone = "file:" + System.currentTimeMillis()
    val file: File = toneFile(store, tone).apply { parentFile!!.mkdirs() }
    try {
        c.contentResolver.openInputStream(uri)!!.use { i -> file.outputStream().use { i.copyTo(it) } }
        MediaPlayer().run { try { setDataSource(file.path); prepare() } finally { release() } }
    } catch (e: Exception) { file.delete(); throw e }
    // Drop copies that no alarm uses any more.
    val used = store.alarms.map { it.tone } + store.test.alarm.tone + tone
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HeadingRow(tr("الرنة تبدأ بصوت", "Ring starts"), tr("وتعلى كل ٣٠ ثانية", "Louder every 30 seconds"))
            val starts = listOf(20, 40, 65)
            Segments(listOf(tr("هادي", "Soft"), tr("متوسط", "Medium"), tr("عالي", "Loud")), starts.indexOf(s.startVolume)) { s.startVolume = starts[it]; s.store.startVolume = s.startVolume }
        }
        BigButton(tr("افتح وضع الاختبار", "Open test mode"), Modifier.fillMaxWidth(), p.surface, p.ink, 50.dp, 15.sp, onTest)
        if (s.missing.isNotEmpty()) NeedsCard(s)
        else T(tr("كل الأذونات اللي المنبه محتاجها شغالة.", "Everything the alarm needs is allowed."), 14.sp, color = p.muted)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(tr("خلي الموبايل مايقفلش التطبيق", "Keep the phone from closing the app"))
            T(phoneAdvice(tr), 14.sp, color = p.muted)
            BigButton(tr("افتح إعدادات التطبيق", "Open app settings"), Modifier.fillMaxWidth(), p.surface, p.ink, 50.dp, 15.sp) {
                c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))
            }
        }
    }
}

/** Try every part of the alarm without the noise. Nothing here changes a real alarm. */
@Composable
private fun TestScreen(s: AppState, onTone: () -> Unit, onPractice: () -> Unit, onDone: () -> Unit) {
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
            Segments(listOf(tr("أنا أتحكم فيه", "I set it"), tr("زي المنبه الحقيقي", "Like a real alarm")), if (t.volume == TestSetup.REAL) 1 else 0) {
                s.saveTest(t.copy(volume = if (it == 1) TestSetup.REAL else 20))
            }
            if (t.volume == TestSetup.REAL) T(tr("بيبدأ بصوت مقبول ويعلى كل ٣٠ ثانية، ومعاه اهتزاز.", "Starts bearable, gets louder every 30 seconds, and vibrates."), 13.sp, color = p.muted)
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
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.surface).clickable(role = Role.Button, onClick = onTone).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                T(tr("النغمة: ", "Tone: ") + tr.tone(a), 15.sp, Modifier.weight(1f), lines = 1)
                T(tr("غيّر", "Change"), 15.sp, weight = FontWeight.Bold)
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

private fun phoneAdvice(tr: Tr) = when (Build.MANUFACTURER.lowercase()) {
    "samsung" -> tr(
        "سامسونج: الإعدادات، العناية بالجهاز، البطارية، حدود الاستخدام في الخلفية، وضيف صحّيني في \"تطبيقات لا تدخل في السكون أبدًا\".",
        "Samsung: Settings, Device care, Battery, Background usage limits, then add Sa7eny to \"Never sleeping apps\".",
    )
    "xiaomi", "redmi", "poco" -> tr(
        "شاومي: من إعدادات التطبيق شغّل \"التشغيل التلقائي\"، وخلي توفير البطارية \"بدون قيود\"، واسمح بالعرض على شاشة القفل.",
        "Xiaomi: in the app settings turn on Autostart, set battery saver to No restrictions, and allow showing on the lock screen.",
    )
    "oppo", "realme", "oneplus", "vivo", "huawei", "honor", "tecno", "infinix" -> tr(
        "من إعدادات التطبيق اسمح بالتشغيل التلقائي والعمل في الخلفية، وخلي البطارية من غير قيود.",
        "In the app settings allow auto launch and background activity, and set battery to unrestricted.",
    )
    else -> tr("من إعدادات التطبيق خلي البطارية \"غير مقيّدة\".", "In the app settings, set battery to Unrestricted.")
} + "\n" + tr("ماتعملش \"فرض الإيقاف\" للتطبيق، لأنه بيلغي كل المنبهات لحد ما تفتحه تاني.", "Do not force stop the app: that cancels every alarm until you open it again.")
