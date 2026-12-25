package app.sleeper.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sleeper.core.Settings
import app.sleeper.design.Gap
import app.sleeper.design.Glyph
import app.sleeper.design.Icons
import app.sleeper.design.Ink
import app.sleeper.design.MainButton
import app.sleeper.design.Mark
import app.sleeper.design.T
import app.sleeper.design.Type
import app.sleeper.design.dawn
import java.time.LocalDateTime

/** Three screens: what it is, when you wake, what it needs. The eye opens as you go. */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun Welcome(s: Settings, now: LocalDateTime, top: Dp, bottom: Dp, onChange: (Settings) -> Unit, onPermissions: () -> Unit, start: Int = 0) {
    var page by remember { mutableStateOf(start) }
    val light by animateFloatAsState(listOf(0.34f, 0.12f, 0.2f)[page], tween(1200))
    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(1600, 200, FastOutSlowInEasing)) }

    Box(Modifier.fillMaxSize().background(Ink.room)) {
        Canvas(Modifier.fillMaxSize()) { dawn(light * intro.value) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xCC0B0A09))))
        Column(Modifier.fillMaxSize().padding(top = top, bottom = bottom + 18.dp).padding(horizontal = 24.dp)) {
            AnimatedContent(page, Modifier.weight(1f), transitionSpec = { (fadeIn(tween(420, 140)) + slideInVertically(tween(520, 100)) { it / 14 }) togetherWith fadeOut(tween(160)) }) { at ->
                Column(Modifier.fillMaxSize()) {
                    when (at) {
                        0 -> {
                            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Mark(190.dp, rays = intro.value) }
                            T("Film your night.\nFlex your hours.", Type.display(58.sp)); Gap(14.dp)
                            T("Sleeper turns eight hours of you, a blanket and gravity into a few seconds of film. Then it wakes you with a sunrise.", Type.text(17.sp, Color(0xFFD9D0C2)))
                            Gap(30.dp)
                        }
                        1 -> {
                            Gap(28.dp)
                            T("When do you\nget up?", Type.display(52.sp))
                            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                                WakeDial(s.alarmHour * 60 + s.alarmMinute, now, 316.dp) { onChange(s.copy(alarmHour = it / 60, alarmMinute = it % 60)) }
                            }
                            T("Turn the ring. The lit part is the sleep you'd get if you went to bed now.", Type.text(16.sp, Color(0xFFD9D0C2)))
                            Gap(26.dp)
                        }
                        else -> {
                            Gap(28.dp)
                            T("What should we\ncall you?", Type.display(52.sp)); Gap(20.dp)
                            NoteField(s.name, "First name", single = true) { onChange(s.copy(name = it.take(24))) }
                            Box(Modifier.weight(1f))
                            T("Android will ask you about three things", Type.text(15.sp, weight = FontWeight.SemiBold)); Gap(14.dp)
                            Need(Icons.Camera, "Camera", "Films the timelapse. It stays on this phone.")
                            Need(Icons.Mic, "Microphone", "Hears snoring. Worked out here, never uploaded.")
                            Need(Icons.Bell, "Notifications", "Lets the alarm ring over a locked screen.")
                            Gap(20.dp)
                        }
                    }
                }
            }
            Row(Modifier.padding(bottom = 16.dp).align(Alignment.CenterHorizontally), Arrangement.spacedBy(6.dp)) {
                repeat(3) { i -> val w by animateFloatAsState(if (i == page) 22f else 6f); Box(Modifier.size(w.dp, 6.dp).background(if (i == page) Ink.linen else Color.White.copy(alpha = 0.25f), CircleShape)) }
            }
            MainButton(if (page == 0) "Get started" else "Continue", Modifier.fillMaxWidth()) { if (page < 2) page++ else onPermissions() }
        }
    }
}

@Composable
private fun Need(icon: ImageVector, title: String, line: String) = Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(42.dp).background(Color.White.copy(alpha = 0.1f), CircleShape), Alignment.Center) { Glyph(icon, 19.dp) }
    Gap(14.dp)
    Column { T(title, Type.text(16.sp, weight = FontWeight.SemiBold)); T(line, Type.text(14.sp, Color(0xFFC9BFB1))) }
}
