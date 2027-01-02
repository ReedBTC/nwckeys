package com.nwckeys.ui

import android.content.Context
import android.util.Size
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nwckeys.core.SafeLog
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The camera, used for one thing: reading a QR code on the Add screen. The only file that
 * touches the camera. Frames are looked at in memory, one at a time, and dropped; nothing
 * is photographed, recorded or saved. The camera stops once [onFound] says it has what it
 * needs (it returns true), when the screen closes, or when the app leaves the screen. Until
 * then each new code is passed on once; the same code held in view is not passed again.
 */
@Composable
fun QrScanner(onFound: (String) -> Boolean, onFailed: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val found by rememberUpdatedState(onFound)
    val failed by rememberUpdatedState(onFailed)
    val viewfinder = remember { Viewfinder(context) }
    // Width over height of the picture as it appears on screen, once the camera says.
    var shape by remember { mutableStateOf<Float?>(null) }

    DisposableEffect(owner) {
        val worker = Executors.newSingleThreadExecutor()
        val stopped = AtomicBoolean(false)
        var last: String? = null // Touched only on the worker thread.
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                if (stopped.get()) return@addListener
                try {
                    val provider = future.get()
                    val preview = Preview.Builder().build()
                    preview.setSurfaceProvider(context.mainExecutor) { request ->
                        shape = viewfinder.shapeFor(request.resolution)
                        viewfinder.attach(request)
                    }
                    // Frames near 1080p: the default (640 by 480) is too coarse for the dense codes
                    // of a transfer shown on another phone's screen.
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                                )
                                .build(),
                        )
                        .build()
                    var sized = false // Touched only on the worker thread.
                    analysis.setAnalyzer(worker) { image ->
                        if (!sized) {
                            sized = true
                            SafeLog.event("scan_frames", "width" to image.width, "height" to image.height)
                        }
                        val text = try {
                            val plane = image.planes[0]
                            val buffer = plane.buffer
                            val bytes = ByteArray(buffer.remaining()).also(buffer::get)
                            QrCodes.decode(bytes, image.width, image.height, plane.rowStride)
                        } finally {
                            image.close()
                        }
                        if (text != null && text != last && !stopped.get()) {
                            last = text
                            context.mainExecutor.execute {
                                if (!stopped.get() && found(text) && stopped.compareAndSet(false, true)) {
                                    provider.unbindAll()
                                }
                            }
                        }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                } catch (e: Exception) {
                    // No usable camera, or it is in use elsewhere. Pasting still works.
                    if (stopped.compareAndSet(false, true)) failed()
                }
            },
            context.mainExecutor,
        )
        onDispose {
            stopped.set(true)
            if (future.isDone) {
                try {
                    future.get().unbindAll()
                } catch (e: Exception) {
                    // Nothing was bound.
                }
            }
            worker.shutdown()
        }
    }

    // The picture fills the frame it is given and is cropped, not squashed, to fit.
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        val ratio = shape ?: 0.75f
        val width = maxOf(maxWidth, maxHeight * ratio)
        AndroidView(factory = { viewfinder.view }, modifier = Modifier.requiredSize(width, width / ratio))
    }
}

/**
 * Where the camera's picture is drawn: a plain SurfaceView, which shows frames and keeps
 * none. Android rotates the picture for the screen itself; only its shape is worked out here.
 */
private class Viewfinder(context: Context) : SurfaceHolder.Callback {
    val view = SurfaceView(context).also { it.holder.addCallback(this) }
    private var pending: SurfaceRequest? = null
    private var ready: Size? = null

    fun shapeFor(resolution: Size): Float {
        val rotation = view.display?.rotation ?: Surface.ROTATION_0
        val upright = rotation == Surface.ROTATION_0 || rotation == Surface.ROTATION_180
        // Camera sizes are given landscape; held upright the picture is the other way round.
        return if (upright) resolution.height.toFloat() / resolution.width else resolution.width.toFloat() / resolution.height
    }

    fun attach(request: SurfaceRequest) {
        pending?.willNotProvideSurface()
        pending = request
        val size = request.resolution
        if (ready == size) provide() else view.holder.setFixedSize(size.width, size.height)
    }

    private fun provide() {
        val request = pending ?: return
        pending = null
        request.provideSurface(view.holder.surface, view.context.mainExecutor) { }
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        ready = Size(width, height)
        if (pending?.resolution == ready) provide()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        ready = null
        pending?.willNotProvideSurface()
        pending = null
    }
}
