package app.sleeper.night

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.util.concurrent.Executors

/**
 * The one camera, shared by the viewfinder and the night. It belongs to the app rather than to a
 * screen, so filming carries on when the screen is dark. All calls are on the main thread.
 */
object Eye : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    private val worker = Executors.newSingleThreadExecutor()

    private var provider: ProcessCameraProvider? = null
    private var viewer: Preview.SurfaceProvider? = null
    private var frames: ((ImageProxy) -> Unit)? = null
    private var camera: Camera? = null
    private var front = true
    private var zoom = 1f
    private var bound = ""
    var turn: Int = Surface.ROTATION_0
    /** True when the last attempt to open the camera failed, for example because another app holds it. */
    var failed = false; private set

    fun look(context: Context, front: Boolean, zoom: Float) { this.front = front; this.zoom = zoom; refresh(context); runCatching { applyZoom() } }
    fun show(context: Context, surface: Preview.SurfaceProvider) { viewer = surface; bound = ""; refresh(context) }
    fun hide(context: Context, surface: Preview.SurfaceProvider) { if (viewer === surface) { viewer = null; refresh(context) } }
    /** Starts handing frames to [take], or stops and lets the camera cool down when null. */
    fun film(context: Context, take: ((ImageProxy) -> Unit)?) { if ((take == null) == (frames == null) && take === frames) return; frames = take; refresh(context) }

    private fun refresh(context: Context) {
        val app = context.applicationContext
        val p = provider
        if (p == null) {
            if (viewer == null && frames == null) return
            val f = ProcessCameraProvider.getInstance(app)
            f.addListener({ runCatching { provider = f.get(); registry.currentState = Lifecycle.State.RESUMED; bind() }.onFailure { failed = true; Log.w("Sleeper", "no camera", it) } }, ContextCompat.getMainExecutor(app))
        } else bind()
    }

    private fun bind() {
        val p = provider ?: return
        val want = "$front ${viewer.hashCode()} ${frames != null} $turn"
        if (want == bound) return
        bound = want
        p.unbindAll(); camera = null
        if (viewer == null && frames == null) return
        val preferred = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val selector = when {
            p.hasCamera(preferred) -> preferred
            p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
            p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
            else -> { failed = true; return }
        }
        val cases = buildList {
            viewer?.let { v -> add(Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY).build()).build().apply { surfaceProvider = v }) }
            if (frames != null) add(analysis(p, selector))
        }
        runCatching { camera = p.bindToLifecycle(this, selector, *cases.toTypedArray()); failed = false; applyZoom() }
            .onFailure { failed = true; bound = ""; Log.w("Sleeper", "camera would not open", it) }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun analysis(p: ProcessCameraProvider, selector: CameraSelector): ImageAnalysis {
        val b = ImageAnalysis.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY).setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetRotation(turn)
        if (viewer == null) runCatching {
            // With nobody watching, let the sensor run as slowly as it can: longer exposures see more in the dark and draw less power.
            val info = Camera2CameraInfo.from(p.getCameraInfo(selector))
            info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.minWithOrNull(compareBy<Range<Int>>({ it.lower }, { it.upper }))
                ?.let { Camera2Interop.Extender(b).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
        }
        return b.build().apply { setAnalyzer(worker) { img -> frames?.invoke(img) ?: img.close() } }
    }

    private fun applyZoom() {
        val c = camera ?: return
        val z = c.cameraInfo.zoomState.value ?: return
        c.cameraControl.setZoomRatio(zoom.coerceIn(z.minZoomRatio, z.maxZoomRatio))
    }

    /** The zoom steps this camera can really do. */
    fun steps(): List<Float> {
        val z = camera?.cameraInfo?.zoomState?.value ?: return listOf(1f)
        return listOf(0.6f, 1f, 1.5f, 2f).filter { it >= z.minZoomRatio - 0.05f && it <= z.maxZoomRatio }.ifEmpty { listOf(1f) }
    }
}
