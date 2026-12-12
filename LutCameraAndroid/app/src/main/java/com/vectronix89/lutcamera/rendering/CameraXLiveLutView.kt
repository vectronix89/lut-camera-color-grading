package com.vectronix89.lutcamera.rendering

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.Surface
import android.view.WindowManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.vectronix89.lutcamera.lut.CubeLutData
import com.vectronix89.lutcamera.rendering.gl.GlShaders
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

@Composable
fun CameraXLiveLutView(
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current,
    lut: CubeLutData?,
    intensity: Float,
    modifier: Modifier = Modifier,
    onStatusChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val renderer = remember { CameraLutGlRenderer(context, lifecycleOwner, onStatusChanged) }

    DisposableEffect(lut, intensity) {
        renderer.updateLut(lut, intensity)
        onDispose { }
    }

    DisposableEffect(Unit) {
        onDispose {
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

private class CameraLutGlRenderer(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val onStatusChanged: (String) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile
    private var pendingLut: CubeLutData? = null
    @Volatile
    private var pendingIntensity: Float = 0.85f
    @Volatile
    private var lutDirty: Boolean = true

    private var programId: Int = 0
    private var oesTextureId: Int = 0
    private var lutTexture3DId: Int = 0
    private var activeLutSize: Int = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var glSurfaceView: GLSurfaceView? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private val transformMatrix = FloatArray(16)
    private val portraitTexMatrix = FloatArray(16)
    private val finalTexMatrix = FloatArray(16)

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
        Matrix.setIdentityM(portraitTexMatrix, 0)
        Matrix.setIdentityM(finalTexMatrix, 0)
    }

    fun updateLut(lut: CubeLutData?, intensity: Float) {
        pendingLut = lut
        pendingIntensity = intensity
        lutDirty = true
    }

    fun attachGlSurfaceView(view: GLSurfaceView) {
        glSurfaceView = view
    }

    fun shutdownCamera() {
        cameraProvider?.unbindAll()
        surfaceTexture?.release()
        surfaceTexture = null
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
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
        bindCameraX(st)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        Matrix.setIdentityM(portraitTexMatrix, 0)
        if (height >= width) {
            Matrix.translateM(portraitTexMatrix, 0, 0.5f, 0.5f, 0f)
            Matrix.rotateM(portraitTexMatrix, 0, -90f, 0f, 0f, 1f)
            Matrix.scaleM(portraitTexMatrix, 0, -1f, 1f, 1f)
            Matrix.translateM(portraitTexMatrix, 0, -0.5f, -0.5f, 0f)
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        val st = surfaceTexture ?: return
        st.updateTexImage()
        st.getTransformMatrix(transformMatrix)
        Matrix.multiplyMM(finalTexMatrix, 0, transformMatrix, 0, portraitTexMatrix, 0)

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

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(texLoc)
    }

    private fun uploadLutTexture3D(lut: CubeLutData?) {
        if (lut == null) {
            activeLutSize = 0
            return
        }
        val n = lut.size
        activeLutSize = n
        lut.rgbBuffer.position(0)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTexture3DId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_3D,
            0,
            GLES30.GL_RGB32F,
            n,
            n,
            n,
            0,
            GLES30.GL_RGB,
            GLES30.GL_FLOAT,
            lut.rgbBuffer
        )
        lut.rgbBuffer.position(0)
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
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                onStatusChanged("CameraX Live 3D LUT aktif.")
            } catch (e: Exception) {
                onStatusChanged("Gagal bind CameraX: ${e.message}")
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
