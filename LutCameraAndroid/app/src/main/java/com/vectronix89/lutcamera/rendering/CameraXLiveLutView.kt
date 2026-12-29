package com.vectronix89.lutcamera.rendering

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.WindowManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vectronix89.lutcamera.lut.CubeLutData
import com.vectronix89.lutcamera.rendering.gl.GlShaders
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class LiveCameraController {
    internal var renderer: CameraLutGlRenderer? = null

    fun capturePhoto(onCaptured: (Bitmap?) -> Unit) {
        val r = renderer
        if (r == null) {
            onCaptured(null)
            return
        }
        r.requestSnapshot(onCaptured)
    }

    fun startRecording(
        context: Context,
        resolution: VideoExportResolution,
        onDurationSeconds: (Double) -> Unit
    ): String? {
        val r = renderer ?: return "Kamera belum siap."
        return r.startRecording(context, resolution, onDurationSeconds)
    }

    fun stopRecording(onFinished: (File?) -> Unit) {
        val r = renderer
        if (r == null) {
            onFinished(null)
            return
        }
        r.stopRecording(onFinished)
    }
}

@Composable
fun CameraXLiveLutView(
    controller: LiveCameraController,
    lut: CubeLutData?,
    intensity: Float,
    lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    resolution: VideoExportResolution = VideoExportResolution.RES_1080P,
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current,
    modifier: Modifier = Modifier,
    onStatusChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val renderer = remember { CameraLutGlRenderer(context, lifecycleOwner, onStatusChanged) }

    LaunchedEffect(controller, renderer) {
        controller.renderer = renderer
    }

    DisposableEffect(lut, intensity) {
        renderer.updateLut(lut, intensity)
        onDispose { }
    }

    DisposableEffect(lensFacing, resolution) {
        renderer.updateCameraConfig(lensFacing, resolution)
        onDispose { }
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.renderer = null
            renderer.shutdownCamera()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(3)
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            }
        },
        update = { glView ->
            renderer.attachGlSurfaceView(glView)
        }
    )
}

internal class CameraLutGlRenderer(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val onStatusChanged: (String) -> Unit
) : GLSurfaceView.Renderer {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val encodeExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var pendingLut: CubeLutData? = null
    @Volatile
    private var pendingIntensity: Float = 0.85f
    @Volatile
    private var lutDirty: Boolean = true
    @Volatile
    private var desiredLensFacing: Int = CameraSelector.LENS_FACING_BACK
    @Volatile
    private var desiredResolution: VideoExportResolution = VideoExportResolution.RES_1080P
    @Volatile
    private var pendingSnapshotCallback: ((Bitmap?) -> Unit)? = null

    private var programId: Int = 0
    private var oesTextureId: Int = 0
    private var lutTexture3DId: Int = 0
    private var activeLutSize: Int = 0
    private var activeDomainMin: FloatArray = floatArrayOf(0f, 0f, 0f)
    private var activeDomainMax: FloatArray = floatArrayOf(1f, 1f, 1f)
    private var viewportWidth: Int = 720
    private var viewportHeight: Int = 1280
    private var surfaceTexture: SurfaceTexture? = null
    private var glSurfaceView: GLSurfaceView? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var boundLensFacing: Int = -1
    private val transformMatrix = FloatArray(16)
    private val orientationTexMatrix = FloatArray(16)
    private val finalTexMatrix = FloatArray(16)

    // Live LUT recording state
    private val isRecordingFlag = AtomicBoolean(false)
    private val frameEncodingInFlight = AtomicBoolean(false)
    private var encoder: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var muxerTrackIndex: Int = -1
    private var muxerStarted: Boolean = false
    private var recordingFile: File? = null
    private var recordWidth: Int = 720
    private var recordHeight: Int = 1280
    private var recordStartNs: Long = 0L
    private var lastFrameCaptureNs: Long = 0L
    private var durationCallback: ((Double) -> Unit)? = null

    private val quadCoords = floatArrayOf(
        -1f, -1f, 0f, 1f,
         1f, -1f, 0f, 1f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 0f, 1f
    )

    private val texCoords = floatArrayOf(
        0f, 0f,
        1f, 0f,
        0f, 1f,
        1f, 1f
    )

    private val posBuffer: FloatBuffer = makeFloatBuffer(quadCoords)
    private val texBuffer: FloatBuffer = makeFloatBuffer(texCoords)

    init {
        Matrix.setIdentityM(transformMatrix, 0)
        Matrix.setIdentityM(orientationTexMatrix, 0)
        Matrix.setIdentityM(finalTexMatrix, 0)
    }

    fun updateLut(lut: CubeLutData?, intensity: Float) {
        pendingLut = lut
        pendingIntensity = intensity
        lutDirty = true
    }

    fun updateCameraConfig(lensFacing: Int, resolution: VideoExportResolution) {
        val changed = desiredLensFacing != lensFacing || desiredResolution != resolution
        desiredLensFacing = lensFacing
        desiredResolution = resolution
        val st = surfaceTexture
        if (changed && st != null && boundLensFacing != -1 && !isRecordingFlag.get()) {
            mainHandler.post { bindCameraX(st) }
        }
    }

    fun attachGlSurfaceView(view: GLSurfaceView) {
        glSurfaceView = view
    }

    fun requestSnapshot(onCaptured: (Bitmap?) -> Unit) {
        pendingSnapshotCallback = onCaptured
        glSurfaceView?.requestRender()
    }

    fun startRecording(
        context: Context,
        resolution: VideoExportResolution,
        onDurationSeconds: (Double) -> Unit
    ): String? {
        if (isRecordingFlag.get()) return "Rekaman sudah berjalan."
        val baseW = viewportWidth.coerceAtLeast(2)
        val baseH = viewportHeight.coerceAtLeast(2)
        // Clamp live software readback encoding safely to max 1080p short-side if higher fails encoder setup
        val target = VideoLutExporter.targetDimensions(baseW, baseH, resolution)
        val outFile = File(context.cacheDir, "live_lut_${System.currentTimeMillis()}.mp4")
        if (outFile.exists()) outFile.delete()

        return try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, target.first, target.second).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, resolution.bitRate)
                setInteger(MediaFormat.KEY_FRAME_RATE, 24)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            val mediaMuxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            encoder = codec
            muxer = mediaMuxer
            muxerTrackIndex = -1
            muxerStarted = false
            recordingFile = outFile
            recordWidth = target.first
            recordHeight = target.second
            recordStartNs = System.nanoTime()
            lastFrameCaptureNs = 0L
            durationCallback = onDurationSeconds
            frameEncodingInFlight.set(false)
            isRecordingFlag.set(true)
            null
        } catch (e: Exception) {
            outFile.delete()
            "Resolusi ${resolution.label} tidak didukung untuk rekaman langsung (${e.message ?: "error"})."
        }
    }

    fun stopRecording(onFinished: (File?) -> Unit) {
        if (!isRecordingFlag.getAndSet(false)) {
            mainHandler.post { onFinished(null) }
            return
        }
        encodeExecutor.execute {
            val codec = encoder
            val mediaMuxer = muxer
            val file = recordingFile
            val bufferInfo = MediaCodec.BufferInfo()
            var ok = false
            try {
                if (codec != null && mediaMuxer != null) {
                    val eosIdx = codec.dequeueInputBuffer(10_000L)
                    if (eosIdx >= 0) {
                        val ptsUs = ((System.nanoTime() - recordStartNs) / 1000L).coerceAtLeast(1L)
                        codec.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    }
                    drainLiveEncoder(codec, mediaMuxer, bufferInfo, endOfStream = true)
                    if (muxerStarted) {
                        mediaMuxer.stop()
                    }
                    ok = file != null && file.exists() && file.length() > 0L
                }
            } catch (_: Exception) {
                ok = false
            } finally {
                try { codec?.stop(); codec?.release() } catch (_: Exception) {}
                try { mediaMuxer?.release() } catch (_: Exception) {}
                encoder = null
                muxer = null
                muxerTrackIndex = -1
                muxerStarted = false
                recordingFile = null
                durationCallback = null
                if (!ok) {
                    file?.delete()
                }
                mainHandler.post { onFinished(if (ok) file else null) }
            }
        }
    }

    fun shutdownCamera() {
        if (isRecordingFlag.get()) {
            stopRecording { }
        }
        mainHandler.post {
            try {
                cameraProvider?.unbindAll()
            } catch (_: Exception) {
            }
        }
        surfaceTexture?.release()
        surfaceTexture = null
        boundLensFacing = -1
        encodeExecutor.shutdown()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.055f, 0.059f, 0.071f, 1f)
        programId = buildProgram(GlShaders.VERTEX_SHADER, GlShaders.FRAGMENT_SHADER_OES)

        val texIds = IntArray(2)
        GLES20.glGenTextures(2, texIds, 0)
        oesTextureId = texIds[0]
        lutTexture3DId = texIds[1]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val st = SurfaceTexture(oesTextureId).apply {
            setOnFrameAvailableListener { glSurfaceView?.requestRender() }
        }
        surfaceTexture = st
        mainHandler.post { bindCameraX(st) }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(2)
        viewportHeight = height.coerceAtLeast(2)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
        updateOrientationMatrix(viewportWidth, viewportHeight)
        val st = surfaceTexture
        if (st != null && boundLensFacing != -1 && !isRecordingFlag.get()) {
            mainHandler.post { bindCameraX(st) }
        }
    }

    private fun updateOrientationMatrix(width: Int, height: Int) {
        Matrix.setIdentityM(orientationTexMatrix, 0)
        if (height >= width) {
            Matrix.translateM(orientationTexMatrix, 0, 0.5f, 0.5f, 0f)
            Matrix.rotateM(orientationTexMatrix, 0, -90f, 0f, 0f, 1f)
            Matrix.scaleM(orientationTexMatrix, 0, -1f, 1f, 1f)
            Matrix.translateM(orientationTexMatrix, 0, -0.5f, -0.5f, 0f)
        }
        if (desiredLensFacing == CameraSelector.LENS_FACING_FRONT) {
            Matrix.translateM(orientationTexMatrix, 0, 0.5f, 0.5f, 0f)
            Matrix.scaleM(orientationTexMatrix, 0, -1f, 1f, 1f)
            Matrix.translateM(orientationTexMatrix, 0, -0.5f, -0.5f, 0f)
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        val st = surfaceTexture ?: return
        st.updateTexImage()
        st.getTransformMatrix(transformMatrix)
        Matrix.multiplyMM(finalTexMatrix, 0, transformMatrix, 0, orientationTexMatrix, 0)

        if (lutDirty) {
            uploadLutTexture3D(pendingLut)
            lutDirty = false
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(programId)

        val texMatrixLoc = GLES20.glGetUniformLocation(programId, "uTexMatrix")
        if (texMatrixLoc >= 0) {
            GLES20.glUniformMatrix4fv(texMatrixLoc, 1, false, finalTexMatrix, 0)
        }

        val posLoc = GLES20.glGetAttribLocation(programId, "aPosition")
        val texLoc = GLES20.glGetAttribLocation(programId, "aTexCoord")
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 4, GLES20.GL_FLOAT, false, 0, posBuffer)
        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, texBuffer)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "uCameraTex"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexture3DId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(programId, "ulutTexture"), 1)

        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "ulutSize"), activeLutSize.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(programId, "uintensity"), pendingIntensity)
        GLES20.glUniform3fv(GLES20.glGetUniformLocation(programId, "uDomainMin"), 1, activeDomainMin, 0)
        GLES20.glUniform3fv(GLES20.glGetUniformLocation(programId, "uDomainMax"), 1, activeDomainMax, 0)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(texLoc)

        // Capture graded snapshot directly from the GL framebuffer if requested
        val snapCb = pendingSnapshotCallback
        if (snapCb != null) {
            pendingSnapshotCallback = null
            val bmp = readFramebufferBitmap(viewportWidth, viewportHeight)
            mainHandler.post { snapCb(bmp) }
        }

        // Feed ~24fps graded frames to MediaCodec when recording
        if (isRecordingFlag.get() && !frameEncodingInFlight.get()) {
            val nowNs = System.nanoTime()
            if (nowNs - lastFrameCaptureNs >= 40_000_000L) {
                lastFrameCaptureNs = nowNs
                val frameBmp = readFramebufferBitmap(viewportWidth, viewportHeight)
                if (frameBmp != null) {
                    val ptsUs = ((nowNs - recordStartNs) / 1000L).coerceAtLeast(0L)
                    frameEncodingInFlight.set(true)
                    encodeExecutor.execute {
                        try {
                            encodeLiveFrame(frameBmp, ptsUs)
                            val elapsedSec = (nowNs - recordStartNs) / 1_000_000_000.0
                            mainHandler.post { durationCallback?.invoke(elapsedSec) }
                        } finally {
                            frameBmp.recycle()
                            frameEncodingInFlight.set(false)
                        }
                    }
                }
            }
        }
    }

    private fun readFramebufferBitmap(width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        return try {
            val pixelCount = width * height
            val buf = ByteBuffer.allocateDirect(pixelCount * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
            val rgba = IntArray(pixelCount)
            buf.asIntBuffer().get(rgba)

            // Flip vertically (OpenGL bottom-left -> Android top-left) and convert ABGR -> ARGB
            val argb = IntArray(pixelCount)
            for (y in 0 until height) {
                val srcRow = (height - 1 - y) * width
                val dstRow = y * width
                for (x in 0 until width) {
                    val p = rgba[srcRow + x]
                    val r = p and 0xFF
                    val g = (p ushr 8) and 0xFF
                    val b = (p ushr 16) and 0xFF
                    val a = (p ushr 24) and 0xFF
                    argb[dstRow + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(argb, 0, width, 0, 0, width, height)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeLiveFrame(frameBmp: Bitmap, ptsUs: Long) {
        val codec = encoder ?: return
        val mediaMuxer = muxer ?: return
        if (!isRecordingFlag.get()) return

        val scaled = if (frameBmp.width == recordWidth && frameBmp.height == recordHeight) {
            frameBmp
        } else {
            Bitmap.createScaledBitmap(frameBmp, recordWidth, recordHeight, true)
        }
        try {
            val inputId = codec.dequeueInputBuffer(5_000L)
            if (inputId >= 0) {
                val inputImage = codec.getInputImage(inputId)
                if (inputImage != null) {
                    VideoLutExporter.writeImageFromBitmap(scaled, inputImage)
                    codec.queueInputBuffer(inputId, 0, recordWidth * recordHeight * 3 / 2, ptsUs, 0)
                } else {
                    val nv12 = VideoLutExporter.convertRgbaBitmapToNv12(scaled, recordWidth, recordHeight)
                    val inputBuf = codec.getInputBuffer(inputId)
                    inputBuf?.clear()
                    val len = minOf(nv12.size, inputBuf?.remaining() ?: 0)
                    inputBuf?.put(nv12, 0, len)
                    codec.queueInputBuffer(inputId, 0, len, ptsUs, 0)
                }
            }
            drainLiveEncoder(codec, mediaMuxer, MediaCodec.BufferInfo(), endOfStream = false)
        } catch (_: Exception) {
        } finally {
            if (scaled !== frameBmp) scaled.recycle()
        }
    }

    private fun drainLiveEncoder(
        codec: MediaCodec,
        mediaMuxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean
    ) {
        while (true) {
            val outIndex = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) break
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        muxerTrackIndex = mediaMuxer.addTrack(codec.outputFormat)
                        mediaMuxer.start()
                        muxerStarted = true
                    }
                }
                outIndex >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outIndex) ?: continue
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        bufferInfo.size = 0
                    }
                    if (bufferInfo.size > 0 && muxerStarted && muxerTrackIndex >= 0) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        mediaMuxer.writeSampleData(muxerTrackIndex, encodedData, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        }
    }

    private fun uploadLutTexture3D(lut: CubeLutData?) {
        if (lut == null) {
            activeLutSize = 0
            activeDomainMin = floatArrayOf(0f, 0f, 0f)
            activeDomainMax = floatArrayOf(1f, 1f, 1f)
            return
        }
        val n = lut.size
        activeLutSize = n
        activeDomainMin = lut.domainMin.copyOf()
        activeDomainMax = lut.domainMax.copyOf()

        // Use GL_RGB8 (universally hardware-trilinear-filterable on all OpenGL ES 3.0 Android GPUs)
        val table = lut.rgbArray
        val bytes = ByteBuffer.allocateDirect(table.size).order(ByteOrder.nativeOrder())
        for (v in table) {
            bytes.put((v.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte())
        }
        bytes.position(0)

        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexture3DId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D,
            0,
            GLES30.GL_RGB8,
            n,
            n,
            n,
            0,
            GLES30.GL_RGB,
            GLES30.GL_UNSIGNED_BYTE,
            bytes
        )
    }

    @Suppress("DEPRECATION")
    private fun bindCameraX(st: SurfaceTexture) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                val rotation = (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                    ?.defaultDisplay?.rotation ?: Surface.ROTATION_0
                val preview = Preview.Builder()
                    .setTargetRotation(rotation)
                    .build()
                    .also { p ->
                        p.setSurfaceProvider { request ->
                            val res = request.resolution
                            val isPortrait = rotation == Surface.ROTATION_0 || rotation == Surface.ROTATION_180
                            val bufW = if (isPortrait && res.width > res.height) res.height else res.width
                            val bufH = if (isPortrait && res.width > res.height) res.width else res.height
                            st.setDefaultBufferSize(bufW, bufH)
                            val surface = Surface(st)
                            request.provideSurface(surface, ContextCompat.getMainExecutor(context)) {
                                surface.release()
                            }
                        }
                    }
                val selector = CameraSelector.Builder()
                    .requireLensFacing(desiredLensFacing)
                    .build()
                boundLensFacing = desiredLensFacing
                updateOrientationMatrix(viewportWidth, viewportHeight)
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview)
                onStatusChanged("Kamera aktif (${desiredResolution.label}).")
            } catch (e: Exception) {
                onStatusChanged("Gagal mengaktifkan kamera: ${e.message ?: "perangkat tidak mendukung"}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        return GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vShader)
            GLES20.glAttachShader(prog, fShader)
            GLES20.glLinkProgram(prog)
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
        }
    }

    private fun makeFloatBuffer(arr: FloatArray): FloatBuffer {
        return ByteBuffer.allocateDirect(arr.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(arr)
                position(0)
            }
    }
}
