package com.sa7eny.app

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId

/** Dark or light status and navigation icons, to suit what is behind them. */
@Composable
private fun Bars(darkTop: Boolean, darkBottom: Boolean) {
    val w = (LocalContext.current as Activity).window
    SideEffect {
        WindowCompat.getInsetsController(w, w.decorView).run { isAppearanceLightStatusBars = darkTop; isAppearanceLightNavigationBars = darkBottom }
    }
}

/** Shown over the lock screen while ringing. Only a solved puzzle closes it. */
class RingActivity : ComponentActivity() {
    private var ringing by mutableStateOf<Ringing?>(null)
    private var done by mutableStateOf<Done?>(null)

    class Done(val again: Long?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val store = Store(this)
        ringing = store.ringing
        if (ringing == null) { finish(); return }
        setContent {
            val dark = when (store.theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            AppTheme(store.arabic, dark) {
                BackHandler { if (done != null) finish() }
                val d = done
                val r = ringing
                if (d != null) DoneScreen(d.again) { finish() }
                else if (r != null) key(r) { Ring(store, r, { Scheduler.stopTrial(this); finish() }) { done = Done(RingService.solved(this)) } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); refresh() }
    override fun onResume() { super.onResume(); refresh() }

    override fun onStop() {
        super.onStop()
        if (done == null && Store(this).ringing != null) tellService(false)
    }

    private fun tellService(onScreen: Boolean) = runCatching {
        ContextCompat.startForegroundService(this, Intent(this, RingService::class.java).putExtra(RingService.ON_SCREEN, onScreen))
    }

    private fun refresh() {
        val now = Store(this).ringing
        if (now != null) {
            ringing = now; done = null
            tellService(true)
        } else if (done == null) finish()
    }
}

@Composable
private fun Ring(store: Store, r: Ringing, onStop: () -> Unit, onSolved: () -> Unit) {
    val alarm = remember { store.alarm(r.id) }
    var puzzle by remember { mutableStateOf<Puzzle?>(null) }
    fun new() {
        val kind = PuzzleKind.entries.find { r.isTest && it.name == store.test.kind } ?: Puzzles.pick(store.lastPuzzle)
        store.lastPuzzle = kind.name
        puzzle = Puzzles.make(kind, if (r.isRecheck) 0 else alarm?.level ?: 0)
    }
    val p = puzzle
    if (p == null) RingScreen(r, LocalTr.current.ringName(r, alarm), onStop, ::new)
    else key(p) { PuzzleScreen(p, ::new, onStop.takeIf { r.isTest }, onSolved) }
}

@Composable
private fun RingScreen(r: Ringing, name: String, onStop: () -> Unit, onStart: () -> Unit) {
    val tr = LocalTr.current
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = Instant.now() } }
    val t = now.atZone(ZoneId.systemDefault())
    val wave by rememberInfiniteTransition("wave").animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), "wave")

    Bars(darkTop = false, darkBottom = true)
    Box(Modifier.fillMaxSize().background(Night)) {
        Canvas(Modifier.fillMaxSize()) {
            val sun = size.width * .44f
            val c = Offset(size.width / 2, size.height - sun * .75f)
            for (k in 0..1) { val f = (wave + k * .5f) % 1f; drawCircle(Sun, sun * (1 + f * .7f), c, alpha = .5f * (1 - f)) }
            drawCircle(Sun, sun, c)
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (r.isTest) BigButton(tr("وقف الاختبار", "Stop test"), bg = Color.White, height = 46.dp, size = 15.sp, onClick = onStop)
            Spacer(Modifier.weight(.35f))
            T(name, 22.sp, weight = FontWeight.Bold, color = Color.White, align = TextAlign.Center)
            T(tr.clock(t.hour, t.minute), 96.sp, weight = FontWeight.ExtraBold, color = Color.White, lineHeight = 120.sp, lines = 1)
            T(if (t.hour < 12) tr("صباحًا", "AM") else tr("مساءً", "PM"), 22.sp, color = Color.White)
            Spacer(Modifier.weight(1f))
            T(if (r.isTest) tr("ده اختبار، تقدر\nتوقفه في أي وقت", "This is a test, you can\nstop it at any time") else tr("الصوت مش هيقف\nغير لما تحل اللغز", "The sound stops only\nwhen you solve the puzzle"), 16.sp, weight = FontWeight.Bold, color = Navy, align = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            BigButton(tr("ابدأ اللغز", "Start puzzle"), Modifier.fillMaxWidth(), Navy, Color.White, 64.dp, 19.sp, onStart)
        }
    }
}

@Composable
fun PuzzleScreen(p: Puzzle, onOther: () -> Unit, onStop: (() -> Unit)? = null, onSolved: () -> Unit) {
    val tr = LocalTr.current
    var reveal by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }
    // Night to dawn, one step of sky for each round solved.
    val skies = listOf(Night to Color.White, Dusk to Navy, Rose to Navy)
    val at = if (p.rounds.size == 2 && step == 1) 2 else step
    val bg by animateColorAsState(skies[at].first, tween(600), label = "sky")
    val fg = skies[at].second
    val next: () -> Unit = { if (step + 1 < p.rounds.size) step += 1 else onSolved() }

    Bars(darkTop = fg == Navy, darkBottom = !LocalPalette.current.dark)
    Column(Modifier.fillMaxSize().background(bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), Arrangement.SpaceBetween) {
            T(tr("لغز ${tr.digits(step + 1)} من ${tr.digits(p.rounds.size)}", "Puzzle ${step + 1} of ${p.rounds.size}"), 16.sp, weight = FontWeight.Bold, color = fg)
            T(tr("مستوى ", "Level: ") + tr.level(p.level), 16.sp, weight = FontWeight.Bold, color = fg)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
            val quiet = fg.copy(alpha = .16f)
            BigButton(tr("لغز تاني", "Other puzzle"), Modifier.weight(1f), quiet, fg, 46.dp, 14.sp, onOther)
            if (onStop != null) {
                BigButton(if (reveal) tr("اخفي الحل", "Hide answer") else tr("وريني الحل", "Show answer"), Modifier.weight(1.15f), quiet, fg, 46.dp, 14.sp) { reveal = !reveal }
                BigButton(tr("وقف", "Stop"), Modifier.weight(.8f), Color.White, Navy, 46.dp, 14.sp, onStop)
            }
        }
        key(step) {
            when (val r = p.rounds[step]) {
                is MathRound -> MathPuzzle(r, at, step > 0, reveal, next)
                is MemoryRound -> MemoryPuzzle(r, at, reveal, next)
                is OrderRound -> OrderPuzzle(r, at, reveal, next)
            }
        }
    }
}

/** The sun fills the space above the panel, and sits higher each round. */
@Composable
private fun ColumnScope.SunArea(at: Int, content: @Composable ColumnScope.() -> Unit) {
    val rise by animateDpAsState((14 - at * 12).dp, tween(600), label = "rise")
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
        Column(
            Modifier.offset(y = rise).size(min(290.dp, min(maxHeight - 48.dp, maxWidth - 40.dp))).clip(CircleShape).background(Sun),
            Arrangement.Center, Alignment.CenterHorizontally, content,
        )
    }
}

/** Outlines the right answer in test mode. */
private fun Modifier.hint(on: Boolean, corner: Dp) = if (on) border(4.dp, Color(0xFFD9743A), RoundedCornerShape(corner)) else this

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)).background(LocalPalette.current.bg)
            .navigationBarsPadding().padding(20.dp),
        Arrangement.spacedBy(10.dp), content = content,
    )

@Composable
private fun Note(text: String) = T(text, 15.sp, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, FontWeight.Bold, Navy, TextAlign.Center)

@Composable
private fun ColumnScope.MathPuzzle(r: MathRound, at: Int, after: Boolean, reveal: Boolean, onSolved: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    var typed by remember { mutableStateOf("") }
    var note by remember { mutableStateOf(if (after) tr("صح، كمّل", "Right, keep going") else "") }
    SunArea(at) {
        T(tr.digits(r.text) + " = " + tr("؟", "?"), 32.sp, weight = FontWeight.Bold, color = Navy, lines = 1)
        T(tr.digits(typed), 46.sp, Modifier.widthIn(min = 110.dp), FontWeight.ExtraBold, Navy, TextAlign.Center, 1)
        Box(Modifier.width(110.dp).height(4.dp).background(Navy))
        Spacer(Modifier.height(8.dp))
        Note(if (reveal) tr("الحل ", "Answer ") + tr.digits(r.answer) else note)
    }
    Panel {
        // Number pads run left to right in Arabic too.
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
            listOf("123", "456", "789", "<0>").forEach { row ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    row.forEach { k ->
                        val main = k == '>'
                        val label = when (k) { '<' -> tr("مسح", "Delete"); '>' -> tr("تأكيد", "Enter"); else -> tr.digits(k) }
                        Box(
                            Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(24.dp)).background(if (main) Sun else p.surface).clickable(role = Role.Button) {
                                note = ""
                                when (k) {
                                    '<' -> typed = typed.dropLast(1)
                                    '>' -> if (typed.isNotEmpty()) {
                                        if (typed.toInt() == r.answer) onSolved() else { typed = ""; note = tr("مش صح، جرّب تاني", "Not right, try again") }
                                    }
                                    else -> if (typed.length < 4) typed += k
                                }
                            },
                            Alignment.Center,
                        ) { T(label, if (k.isDigit()) 27.sp else 17.sp, weight = FontWeight.Bold, color = if (main) Navy else p.ink) }
                    }
                }
            }
        }
    }
}

/**
 * The squares stay lit until the person says they have them. Two wrong taps light them up again,
 * so tapping everything does not work, but one slip costs nothing.
 */
@Composable
private fun ColumnScope.MemoryPuzzle(r: MemoryRound, at: Int, reveal: Boolean, onSolved: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    var show by remember { mutableStateOf(true) }
    var found by remember { mutableStateOf(emptySet<Int>()) }
    var wrong by remember { mutableStateOf(emptySet<Int>()) }
    var note by remember { mutableStateOf("") }
    val ready = tr("حفظتها", "Got it")
    fun look(why: String) { show = true; found = emptySet(); wrong = emptySet(); note = why }
    SunArea(at) {
        T(
            if (show) tr("احفظ أماكن\nالمربعات الصفرا", "Remember the\nyellow squares") else tr("دوس على المربعات\nاللي كانت صفرا", "Tap the squares\nthat were yellow"),
            20.sp, weight = FontWeight.Bold, color = Navy, align = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Note(note.ifEmpty { if (show) tr("وبعدها دوس $ready", "Then tap $ready") else tr("${tr.digits(found.size)} من ${tr.digits(r.cells.size)}", "${found.size} of ${r.cells.size}") })
    }
    Panel {
        Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 300.dp), Arrangement.spacedBy(10.dp)) {
            repeat(r.size) { y ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    repeat(r.size) { x ->
                        val i = y * r.size + x
                        val lit = if (show) i in r.cells else i in found
                        val bad = i in wrong
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(if (lit) Sun else if (bad) p.off else p.surface)
                                .hint(reveal && !lit && i in r.cells, 20.dp)
                                .clickable(enabled = !lit || show, role = Role.Button) {
                                    when {
                                        show -> note = tr("احفظها ودوس $ready", "Learn them, tap $ready")
                                        i in r.cells -> { note = ""; found = found + i; if (found.size == r.cells.size) onSolved() }
                                        bad -> Unit
                                        wrong.isEmpty() -> { wrong = setOf(i); note = tr("مش ده، فاضل محاولة", "Not that one, one try left") }
                                        else -> look(tr("غلطتين، بص عليها تاني", "Two misses, look again"))
                                    }
                                }.semantics { contentDescription = tr("مربع ", "Square ") + tr.digits(i + 1) + if (lit) tr(" منور", " lit") else "" },
                            Alignment.Center,
                        ) { if (bad) T("×", 30.sp, weight = FontWeight.Bold, color = p.ink) }
                    }
                }
            }
        }
        if (show) BigButton(ready, Modifier.fillMaxWidth(), height = 56.dp) { show = false; note = "" }
        else BigButton(tr("وريني المربعات تاني", "Show the squares again"), Modifier.fillMaxWidth(), p.surface, p.ink, 56.dp, 15.sp) { look("") }
    }
}

@Composable
private fun ColumnScope.OrderPuzzle(r: OrderRound, at: Int, reveal: Boolean, onSolved: () -> Unit) {
    val tr = LocalTr.current
    val p = LocalPalette.current
    val sorted = remember { r.numbers.sorted() }
    var count by remember { mutableIntStateOf(0) }
    var wrong by remember { mutableStateOf(false) }
    SunArea(at) {
        T(tr("دوس على الأرقام\nمن الصغير للكبير", "Tap the numbers\nsmallest to largest"), 20.sp, weight = FontWeight.Bold, color = Navy, align = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Note(if (wrong) tr("غلط، ابدأ من الأول", "Wrong, start over") else tr("${tr.digits(count)} من ${tr.digits(sorted.size)}", "$count of ${sorted.size}"))
    }
    Panel {
        r.numbers.chunked(r.columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                row.forEach { n ->
                    val done = sorted.indexOf(n) < count
                    Box(
                        Modifier.weight(1f).height(if (r.numbers.size > 9) 68.dp else 78.dp).clip(RoundedCornerShape(24.dp)).background(if (done) Sun else p.surface)
                            .hint(reveal && sorted.getOrNull(count) == n, 24.dp)
                            .clickable(enabled = !done, role = Role.Button) {
                                if (sorted[count] == n) { wrong = false; count++; if (count == sorted.size) onSolved() } else { wrong = true; count = 0 }
                            },
                        Alignment.Center,
                    ) { T(tr.digits(n), 27.sp, weight = FontWeight.Bold, color = if (done) Navy else p.ink) }
                }
            }
        }
    }
}

@Composable
private fun DoneScreen(again: Long?, onClose: () -> Unit) {
    val tr = LocalTr.current
    val hour = Instant.now().atZone(ZoneId.systemDefault()).hour
    Bars(darkTop = true, darkBottom = true)
    Column(Modifier.fillMaxSize().background(Day).statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
        Spacer(Modifier.weight(.25f))
        Box(Modifier.size(200.dp).align(Alignment.CenterHorizontally).clip(CircleShape).background(Sun))
        Spacer(Modifier.weight(.35f))
        T(if (hour in 3..11) tr("صباح الخير", "Good morning") else tr("برافو عليك", "Well done"), 44.sp, weight = FontWeight.ExtraBold, color = Navy, lineHeight = 60.sp)
        T(
            if (again != null) tr(
                "الصوت وقف. هيرن تاني الساعة ${tr.clock(Instant.ofEpochMilli(again))} عشان نتأكد إنك لسه صاحي.",
                "The sound is off. It rings again at ${tr.clock(Instant.ofEpochMilli(again))} to check you are still up.",
            ) else tr("الصوت وقف، ومفيش رنة تانية.", "The sound is off, with no second ring."),
            18.sp, Modifier.padding(top = 8.dp), color = Navy, lineHeight = 31.sp,
        )
        Spacer(Modifier.weight(1f))
        BigButton(tr("أنا صحيت", "I'm awake"), Modifier.fillMaxWidth(), Navy, Color.White, 60.dp, 18.sp, onClose)
    }
}
