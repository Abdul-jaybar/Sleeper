package app.sleeper.design

import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun T(text: String, style: TextStyle, modifier: Modifier = Modifier, align: TextAlign? = null, lines: Int = Int.MAX_VALUE) =
    BasicText(text, modifier, if (align == null) style else style.copy(textAlign = align), maxLines = lines, overflow = TextOverflow.Ellipsis)

/** A running time. */
@Composable
fun Ticking(text: String, size: androidx.compose.ui.unit.TextUnit, color: Color = Ink.linen, shadow: androidx.compose.ui.graphics.Shadow? = null, modifier: Modifier = Modifier) =
    BasicText(Type.ticking(text), modifier, Type.display(size, color, true).copy(shadow = shadow), maxLines = 1)

@Composable
fun Glyph(icon: ImageVector, size: Dp = 20.dp, color: Color = Ink.linen, modifier: Modifier = Modifier) =
    Image(rememberVectorPainter(icon), null, modifier.size(size), colorFilter = ColorFilter.tint(color))

@Composable fun Gap(size: Dp) = Spacer(Modifier.size(size))

/** Every touch target in the app: it gives a little, and you feel it. */
fun Modifier.press(label: String? = null, enabled: Boolean = true, give: Float = 0.96f, strong: Boolean = false, onClick: () -> Unit) = composed {
    val feel = LocalPlatform.current.feel
    val act by rememberUpdatedState(onClick)
    var down by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (down) give else 1f, spring(0.55f, 900f))
    graphicsLayer { scaleX = scale; scaleY = scale }
        .semantics(mergeDescendants = true) {
            role = Role.Button
            if (label != null) contentDescription = label
            onClick { act(); true }
        }
        .pointerInput(enabled) {
            if (enabled) detectTapGestures(
                onPress = { down = true; tryAwaitRelease(); down = false },
                onTap = { if (strong) feel.press() else feel.tick(); act() },
            )
        }
}

@Composable
fun RoundButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 44.dp, fill: Color = Ink.surface, tint: Color = Ink.linen, onClick: () -> Unit) =
    Box(modifier.press(label, onClick = onClick).size(size).background(fill, CircleShape).border(1.dp, Color.White.copy(alpha = 0.06f), CircleShape), Alignment.Center) {
        Glyph(icon, size * 0.42f, tint)
    }

/** The one loud button on a screen. */
@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) =
    Row(
        modifier.press(enabled = enabled, strong = true, onClick = onClick).height(56.dp)
            .background(if (enabled) Ink.linen else Ink.raised, CircleShape).padding(horizontal = 28.dp),
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        val c = if (enabled) Ink.room else Ink.faint
        if (icon != null) { Glyph(icon, 18.dp, c); Gap(10.dp) }
        T(text, Type.text(16.sp, c, FontWeight.SemiBold), lines = 1)
    }

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, tint: Color = Ink.linen, height: Dp = 48.dp, onClick: () -> Unit) =
    Row(
        modifier.press(onClick = onClick).height(height).background(Ink.raised, RoundedCornerShape(14.dp)).padding(horizontal = 18.dp),
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        if (icon != null) { Glyph(icon, 17.dp, tint); Gap(9.dp) }
        T(text, Type.text(15.sp, tint, FontWeight.SemiBold), lines = 1)
    }

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val fill by animateColorAsState(if (on) Ink.linen else Ink.surface)
    val ink by animateColorAsState(if (on) Ink.room else Ink.dim)
    Box(
        modifier.press(onClick = onClick).semantics { selected = on }.height(38.dp).background(fill, CircleShape)
            .border(1.dp, if (on) Color.Transparent else Ink.line, CircleShape).padding(horizontal = 16.dp),
        Alignment.Center,
    ) { T(text, Type.text(14.sp, ink, FontWeight.Medium), lines = 1) }
}

@Composable
fun Panel(modifier: Modifier = Modifier, pad: Dp = 18.dp, shape: Shape = RoundedCornerShape(22.dp), content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(shape).background(Ink.surface).border(1.dp, Color.White.copy(alpha = 0.045f), shape).padding(pad), content = content)

@Composable
fun Toggle(on: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(if (on) 22.dp else 2.dp, spring(0.7f, 700f))
    val fill by animateColorAsState(if (on) Ink.ember else Ink.line)
    Box(Modifier.press(label, give = 0.94f) { onChange(!on) }.semantics { selected = on }.size(50.dp, 30.dp).background(fill, CircleShape)) {
        Box(Modifier.offset(x, 2.dp).size(26.dp).background(Ink.linen, CircleShape))
    }
}

/** A row of settings: what it is, what it does, and its control. */
@Composable
fun Setting(title: String, line: String? = null, icon: ImageVector? = null, onClick: (() -> Unit)? = null, tint: Color = Ink.linen, trailing: @Composable () -> Unit = {}) =
    Row(
        (if (onClick != null) Modifier.press(give = 0.985f, onClick = onClick) else Modifier).fillMaxWidth().padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Glyph(icon, 19.dp, if (tint == Ink.linen) Ink.dim else tint); Gap(14.dp) }
        Column(Modifier.weight(1f)) {
            T(title, Type.text(16.sp, tint, FontWeight.Medium))
            if (line != null) T(line, Type.small)
        }
        Gap(12.dp)
        trailing()
    }

@Composable fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))

/** Equal segments with a sliding thumb. */
@Composable
fun Segments(options: List<String>, at: Int, modifier: Modifier = Modifier, height: Dp = 44.dp, onPick: (Int) -> Unit) =
    BoxWithConstraints(modifier.fillMaxWidth().height(height).background(Ink.room, RoundedCornerShape(14.dp)).padding(3.dp)) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * at, spring(0.8f, 600f))
        Box(Modifier.offset(x).width(w).fillMaxHeight().background(Ink.raised, RoundedCornerShape(11.dp)))
        Row {
            options.forEachIndexed { i, o ->
                Box(Modifier.width(w).fillMaxHeight().press(give = 0.97f) { onPick(i) }.semantics { selected = i == at }, Alignment.Center) {
                    val c by animateColorAsState(if (i == at) Ink.linen else Ink.faint)
                    T(o, Type.text(14.sp, c, FontWeight.SemiBold), lines = 1)
                }
            }
        }
    }

data class Tab(val icon: ImageVector, val label: String)

/** Three rooms: your nights, tonight, you. */
@Composable
fun TabBar(tabs: List<Tab>, at: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) =
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(horizontal = 28.dp).height(60.dp).clip(CircleShape)
            .background(Color(0xFF131110)).border(1.dp, Color.White.copy(alpha = 0.07f), CircleShape).padding(5.dp),
    ) {
        val w = maxWidth / tabs.size
        val x by animateDpAsState(w * at, spring(0.78f, Spring.StiffnessMediumLow))
        Box(Modifier.offset(x).width(w).fillMaxHeight().background(Ink.linen, CircleShape))
        Row {
            tabs.forEachIndexed { i, t ->
                Box(Modifier.width(w).fillMaxHeight().press(t.label, give = 0.9f) { onPick(i) }.semantics { selected = i == at }, Alignment.Center) {
                    val c by animateColorAsState(if (i == at) Ink.room else Ink.dim)
                    Glyph(t.icon, 23.dp, c)
                }
            }
        }
    }

/** A figure and its name, the way every total in the app is shown. */
@Composable
fun Figure(name: String, value: String, modifier: Modifier = Modifier, align: Alignment.Horizontal = Alignment.CenterHorizontally) =
    Column(modifier, horizontalAlignment = align) {
        T(name, Type.text(12.sp, Ink.faint, FontWeight.Medium), lines = 1)
        Gap(3.dp)
        T(value, Type.display(28.sp), lines = 1)
    }

/** Title bar with a round button either side. */
@Composable
fun Bar(title: String, modifier: Modifier = Modifier, left: @Composable BoxScope.() -> Unit = {}, right: @Composable BoxScope.() -> Unit = {}) =
    Box(modifier.fillMaxWidth().height(56.dp).padding(horizontal = 18.dp), Alignment.Center) {
        Box(Modifier.align(Alignment.CenterStart), content = left)
        T(title, Type.text(17.sp, weight = FontWeight.SemiBold), lines = 1)
        Box(Modifier.align(Alignment.CenterEnd), content = right)
    }

val Page = PaddingValues(horizontal = 20.dp)

/** Lets a scrolling page dissolve under the status bar instead of running into it. */
@Composable
fun TopFade(top: Dp, alpha: () -> Float = { 1f }) = Box(
    Modifier.fillMaxWidth().height(top + 22.dp).graphicsLayer { this.alpha = alpha() }
        .background(Brush.verticalGradient(0f to Ink.room, 0.55f to Ink.room.copy(alpha = 0.9f), 1f to Color.Transparent)),
)
