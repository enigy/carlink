package com.carlink.ui.components

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLSurfaceView
import android.os.Build
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import com.carlink.ui.settings.VideoColor
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import android.opengl.GLES20 as GL

/** Optional video-only pass. Neutral settings continue to use the original direct SurfaceView. */
internal class AdjustedVideoView(
    context: Context,
    private val callback: VideoSurfaceView.Callback,
    private val fallback: () -> Unit,
) : GLSurfaceView(context) {
    private val renderer = ColorRenderer()

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 0, 0, 0)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun adjust(color: VideoColor) {
        renderer.color = color
        requestRender()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = callback.onTouchEvent(event)

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        super.surfaceDestroyed(holder)
        renderer.closeInput()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        renderer.closeInput()
    }

    private inner class ColorRenderer : Renderer {
        @Volatile var color = VideoColor()

        @Volatile private var input: Surface? = null
        private var texture: SurfaceTexture? = null
        private var program: ColorProgram? = null
        private val pending = AtomicBoolean()
        private val matrix = FloatArray(16)
        private var ready = false
        private var lastSpace = -1
        private var textureName = 0

        override fun onSurfaceCreated(
            gl: GL10,
            config: EGLConfig,
        ) {
            textureName = 0
            runCatching { ColorProgram() }.onSuccess { program = it }.onFailure { fail(it) }
        }

        override fun onSurfaceChanged(
            gl: GL10,
            width: Int,
            height: Int,
        ) {
            GL.glViewport(0, 0, width, height)
            if (program == null) return
            if (input != null) {
                texture?.setDefaultBufferSize(width, height)
                post { if (input != null) callback.onSurfaceChanged(width, height) }
                return
            }
            runCatching {
                if (textureName != 0) GL.glDeleteTextures(1, intArrayOf(textureName), 0)
                val names = IntArray(1)
                GL.glGenTextures(1, names, 0)
                textureName = names[0]
                GL.glBindTexture(GL_TEXTURE_EXTERNAL_OES, names[0])
                GL.glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
                GL.glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
                val stream = SurfaceTexture(names[0])
                stream.setDefaultBufferSize(width, height)
                stream.setOnFrameAvailableListener {
                    pending.set(true)
                    requestRender()
                }
                texture = stream
                val surface = Surface(stream)
                input = surface
                post {
                    if (input === surface && isAttachedToWindow) {
                        SurfaceColors.record(this@AdjustedVideoView, "GPU · RGB888")
                        callback.onSurfaceCreated(surface, width, height)
                    }
                }
            }.onFailure { fail(it) }
        }

        override fun onDrawFrame(gl: GL10) {
            val stream = texture ?: return
            runCatching {
                if (pending.getAndSet(false)) {
                    stream.updateTexImage()
                    stream.getTransformMatrix(matrix)
                    ready = true
                    if (Build.VERSION.SDK_INT >= 33 && lastSpace != stream.dataSpace) {
                        lastSpace = stream.dataSpace
                        val space = lastSpace
                        post { if (texture === stream) SurfaceColors.record(this@AdjustedVideoView, "GPU · RGB888", space) }
                    }
                }
                if (ready) program?.draw(matrix, color)
            }.onFailure { fail(it) }
        }

        private fun fail(error: Throwable) {
            program = null
            post {
                if (isAttachedToWindow) {
                    com.carlink.logging.logWarn("[VIDEO_COLOR] GPU unavailable: ${error.message}", tag = "UI")
                    fallback()
                }
            }
        }

        // GLSurfaceView has stopped drawing before either teardown callback gets here.
        fun closeInput() {
            val surface = input ?: return
            input = null
            callback.onSurfaceDestroyed()
            texture?.setOnFrameAvailableListener(null)
            surface.release()
            texture?.release()
            texture = null
            ready = false
            pending.set(false)
            lastSpace = -1
        }
    }
}
