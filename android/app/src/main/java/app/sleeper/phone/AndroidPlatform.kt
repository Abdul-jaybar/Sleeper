package app.sleeper.phone

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.LruCache
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.sleeper.core.Night
import app.sleeper.design.Haptics
import app.sleeper.design.Ink
import app.sleeper.design.Platform
import app.sleeper.night.Eye
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.max

class AndroidPlatform(context: Context) : Platform {
    override val feel: Haptics = Feel(context.applicationContext)
    private val covers = object : LruCache<String, ImageBitmap>(24 * 1024) { override fun sizeOf(k: String, v: ImageBitmap) = v.width * v.height * 4 / 1024 }

    @Composable
    override fun Viewfinder(modifier: Modifier) {
        val context = LocalContext.current
        val s by Store.settings.collectAsStateWithLifecycle()
        val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } }
        val fade = remember { Animatable(0f) }
        LaunchedEffect(s.frontCamera, s.zoom) { Eye.look(context, s.frontCamera, s.zoom) }
        DisposableEffect(view) { Eye.show(context, view.surfaceProvider); onDispose { Eye.hide(context, view.surfaceProvider) } }
        // Let go of the camera with the app in the background, unless the night is using it.
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { Eye.hide(context, view.surfaceProvider) }
        LifecycleEventEffect(Lifecycle.Event.ON_START) { Eye.show(context, view.surfaceProvider) }
        LaunchedEffect(s.frontCamera) {
            fade.snapTo(0f)
            while (view.previewStreamState.value != PreviewView.StreamState.STREAMING) delay(40)
            fade.animateTo(1f, tween(500))
        }
        Box(modifier.clipToBounds().background(Color(0xFF0F0D0B))) { AndroidView({ view }, Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) }
    }

    @Composable
    override fun Cover(night: Night, modifier: Modifier) {
        val image by produceState(covers.get(night.id), night.id, night.cover) {
            if (value == null && night.cover != null) value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(Store.file(night, night.cover).path)?.asImageBitmap() }?.also { covers.put(night.id, it) }
        }
        val i = image
        if (i != null) Image(i, null, modifier, contentScale = ContentScale.Crop) else Box(modifier.background(Ink.surface))
    }

    @OptIn(UnstableApi::class)
    @Composable
    override fun Video(night: Night, playing: Boolean, speed: Float, modifier: Modifier, onProgress: (Float) -> Unit) {
        val context = LocalContext.current
        var live by remember(night.id) { mutableStateOf(false) }
        var held by remember(night.id) { mutableStateOf(playing) }
        // A player is only made for the night being watched; the others are still pictures.
        if (playing) held = true
        val progress by rememberUpdatedState(onProgress)
        Box(modifier.clipToBounds()) {
            Cover(night, Modifier.fillMaxSize())
            if (held && night.video != null) {
                val player = remember(night.id) {
                    ExoPlayer.Builder(context).build().apply { setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(Store.file(night, night.video)))); repeatMode = Player.REPEAT_MODE_ONE; volume = 0f; videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT; prepare() }
                }
                val view = remember(night.id) { TextureView(context).apply { isOpaque = false } }
                DisposableEffect(player) {
                    var size = VideoSize.UNKNOWN
                    fun fit() {
                        if (size.width == 0 || view.width == 0) return
                        val s = max(view.width / size.width.toFloat(), view.height / size.height.toFloat())
                        view.setTransform(Matrix().apply { setScale(size.width * s / view.width, size.height * s / view.height, view.width / 2f, view.height / 2f) })
                    }
                    val l = object : Player.Listener {
                        override fun onVideoSizeChanged(v: VideoSize) { size = v; fit() }
                        override fun onRenderedFirstFrame() { live = true }
                    }
                    val lay = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
                    player.addListener(l); view.addOnLayoutChangeListener(lay); player.setVideoTextureView(view)
                    onDispose { view.removeOnLayoutChangeListener(lay); player.release(); live = false }
                }
                LaunchedEffect(playing, speed) {
                    player.playbackParameters = PlaybackParameters(speed); player.playWhenReady = playing
                    while (playing) { val d = player.duration; if (d > 0) progress((player.currentPosition / d.toFloat()).coerceIn(0f, 1f)); delay(33) }
                    delay(400); if (!playing && !keep) held = false
                }
                LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.playWhenReady = false }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { player.playWhenReady = playing }
                AndroidView({ view }, Modifier.fillMaxSize().graphicsLayer { alpha = if (live) 1f else 0f })
            }
        }
    }

    /** On the detail page a paused film should hold its frame rather than fall back to the cover. */
    var keep = false
}
