package app.sleeper.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** A sheet that follows the thumb and can always be thrown away. */
@Composable
fun Sheet(open: Boolean, bottom: Dp, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val y = remember { Animatable(1f) }
    var height by remember { mutableStateOf(1) }
    val scope = rememberCoroutineScope()
    val feel = LocalPlatform.current.feel
    LaunchedEffect(open) { if (open) y.animateTo(0f, spring(0.86f, 420f)) else y.animateTo(1f, tween(220)) }
    if (!open && y.value >= 1f) return
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1 - y.value).coerceIn(0f, 1f) }.background(Color(0xB3000000)).pointerInput(Unit) { detectTapGestures { onClose() } })
        Column(
            Modifier.align(Alignment.BottomCenter).padding(top = 44.dp).widthIn(max = 560.dp).fillMaxWidth()
                .onSizeChanged { height = it.height.coerceAtLeast(1) }
                .graphicsLayer { translationY = y.value.coerceAtLeast(-0.02f) * height }
                .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Ink.surface)
                .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                .draggable(rememberDraggableState { d -> scope.launch { y.snapTo((y.value + d / height).coerceAtLeast(0f)) } }, Orientation.Vertical,
                    onDragStopped = { v -> if (y.value > 0.28f || v > 1600f) { feel.tick(); onClose() } else scope.launch { y.animateTo(0f, spring(0.8f, 500f)) } })
                .padding(horizontal = 20.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp, bottom = 14.dp).size(38.dp, 4.dp).background(Ink.line, CircleShape))
            content()
            Box(Modifier.size(bottom + 20.dp))
        }
    }
}
