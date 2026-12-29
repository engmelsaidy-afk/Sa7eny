package com.sa7eny.app

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Navy = Color(0xFF17244A)
val Sun = Color(0xFFFFC531)
val Night = Color(0xFF2B3A7E)
val Rose = Color(0xFFF7A6A0)
val Dusk = Color(0xFFD58BB0)
val Day = Color(0xFF8CCBF5)

class Palette(val dark: Boolean) {
    val bg = if (dark) Color(0xFF121A3A) else Color(0xFFE4EEF8)
    val surface = if (dark) Color(0xFF232E5C) else Color.White
    val ink = if (dark) Color(0xFFF3F5FF) else Navy
    val muted = if (dark) Color(0xFFAEB9E0) else Color(0xFF4F5C86)
    val off = if (dark) Color(0xFF3A467A) else Color(0xFFCBD8E8)
    val offKnob = if (dark) Color(0xFF8E9ACB) else Color(0xFF8391B5)
    /** Background of a chosen option, and the text on it. */
    val pick = if (dark) Sun else Navy
    val onPick = if (dark) Navy else Color.White
}

/** The sky at that hour, and the text color that reads on it. */
fun sky(hour: Int): Pair<Color, Color> = when {
    hour < 6 || hour >= 19 -> Night to Color.White
    hour < 8 -> Rose to Navy
    hour < 12 -> Day to Navy
    hour < 17 -> Color(0xFFFFDC7A) to Navy
    else -> Color(0xFFF49A6C) to Navy
}

val LocalTr = staticCompositionLocalOf { Tr(true) }
val LocalPalette = staticCompositionLocalOf { Palette(false) }

private val Alexandria = FontFamily(
    Font(R.font.alexandria_500, FontWeight.Medium),
    Font(R.font.alexandria_700, FontWeight.Bold),
    Font(R.font.alexandria_800, FontWeight.ExtraBold),
)

@Composable
fun AppTheme(arabic: Boolean, dark: Boolean, content: @Composable () -> Unit) {
    val p = Palette(dark)
    val d = LocalDensity.current
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(primary = Sun, background = p.bg, surface = p.surface, onSurface = p.ink)
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalTr provides Tr(arabic),
            LocalPalette provides p,
            LocalLayoutDirection provides if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
            // Big clock digits stop fitting on a phone past this text size.
            LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f)),
            LocalContentColor provides p.ink,
            LocalTextStyle provides TextStyle(fontFamily = Alexandria, fontWeight = FontWeight.Medium, fontSize = 15.sp),
            content = content,
        )
    }
}

@Composable
fun T(
    text: String, size: TextUnit = 15.sp, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Medium,
    color: Color = Color.Unspecified, align: TextAlign? = null, lines: Int = Int.MAX_VALUE, lineHeight: TextUnit = size * 1.5f,
) = Text(text, modifier, color = color, fontSize = size, fontWeight = weight, textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis, lineHeight = lineHeight)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = T(text, 16.sp, modifier, FontWeight.Bold)

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, bg: Color = Sun, fg: Color = Navy, height: Dp = 58.dp, size: TextUnit = 17.sp, onClick: () -> Unit) =
    Box(
        modifier.height(height).clip(CircleShape).background(bg).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        Alignment.Center,
    ) { T(text, size, weight = FontWeight.Bold, color = fg, lines = 1) }

@Composable
fun RoundIcon(@DrawableRes icon: Int, label: String, modifier: Modifier = Modifier, bg: Color = LocalPalette.current.surface, fg: Color = LocalPalette.current.ink, onClick: () -> Unit) =
    Box(modifier.size(48.dp).clip(CircleShape).background(bg).clickable(role = Role.Button, onClick = onClick), Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(22.dp), tint = fg)
    }

@Composable
fun RoundText(text: String, label: String, bg: Color = LocalPalette.current.surface, fg: Color = LocalPalette.current.ink, onClick: () -> Unit) =
    Box(
        Modifier.size(46.dp).clip(CircleShape).background(bg).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        Alignment.Center,
    ) { T(text, 22.sp, weight = FontWeight.Bold, color = fg) }

/** Less and more around a value: − on the left and + on the right, in both languages. */
@Composable
fun Stepper(text: String, width: Dp, less: String, more: String, bg: Color = LocalPalette.current.surface, fg: Color = LocalPalette.current.ink, onStep: (Int) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val plus = LocalTr.current.arabic // the first child is on the right in Arabic
        RoundText(if (plus) "+" else "−", if (plus) more else less, bg, fg) { onStep(if (plus) 1 else -1) }
        T(text, 16.sp, Modifier.widthIn(min = width), FontWeight.Bold, align = TextAlign.Center)
        RoundText(if (plus) "−" else "+", if (plus) less else more, bg, fg) { onStep(if (plus) -1 else 1) }
    }

@Composable
fun RowScope.Option(text: String, on: Boolean, height: Dp = 46.dp, bg: Color = LocalPalette.current.surface, onBg: Color = LocalPalette.current.pick, onFg: Color = LocalPalette.current.onPick, fg: Color = LocalPalette.current.ink, onClick: () -> Unit) =
    Box(
        Modifier.weight(1f).height(height).clip(RoundedCornerShape(15.dp)).background(if (on) onBg else bg)
            .selectable(on, role = Role.RadioButton, onClick = onClick),
        Alignment.Center,
    ) { T(text, 14.sp, weight = FontWeight.Bold, color = if (on) onFg else fg, lines = 1) }

/** Options side by side in one track. */
@Composable
fun Segments(options: List<String>, picked: Int, track: Color = LocalPalette.current.surface, onBg: Color = LocalPalette.current.pick, onFg: Color = LocalPalette.current.onPick, fg: Color = LocalPalette.current.ink, onPick: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp)).background(track).padding(4.dp)) {
        options.forEachIndexed { i, s -> Option(s, i == picked, bg = Color.Transparent, onBg = onBg, onFg = onFg, fg = fg) { onPick(i) } }
    }

/** The sun is up when the alarm is on. */
@Composable
fun SunSwitch(on: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val y by animateDpAsState(if (on) 0.dp else 30.dp, label = "sun")
    val track by animateColorAsState(if (on) Navy else p.off, label = "track")
    val knob by animateColorAsState(if (on) Sun else p.offKnob, label = "knob")
    Box(
        Modifier.size(48.dp, 78.dp).clip(CircleShape).background(track).toggleable(on, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label }.padding(7.dp),
    ) { Box(Modifier.offset(y = y).size(34.dp).clip(CircleShape).background(knob)) }
}

@Composable
fun FlatSwitch(on: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val x by animateDpAsState(if (on) 20.dp else 0.dp, label = "knob")
    Box(
        Modifier.size(64.dp, 44.dp).clip(CircleShape).background(if (on) p.pick else p.off).toggleable(on, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label }.padding(6.dp),
    ) { Box(Modifier.offset(x = x).size(32.dp).clip(CircleShape).background(if (on) (if (p.dark) Navy else Sun) else p.offKnob)) }
}
