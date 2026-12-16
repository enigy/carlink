package com.carlink.ui.components

import com.carlink.ui.settings.VideoColor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.opengl.GLES20 as GL

/** One program per EGL context. The decoder's external texture supplies already converted RGB. */
internal class ColorProgram {
    private val program = GL.glCreateProgram()
    private val vertices =
        ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    init {
        attach(GL.GL_VERTEX_SHADER, VERTEX)
        attach(GL.GL_FRAGMENT_SHADER, FRAGMENT)
        GL.glLinkProgram(program)
        val status = IntArray(1)
        GL.glGetProgramiv(program, GL.GL_LINK_STATUS, status, 0)
        check(status[0] == GL.GL_TRUE) { GL.glGetProgramInfoLog(program) }
        GL.glUseProgram(program)
        val position = GL.glGetAttribLocation(program, "position")
        GL.glEnableVertexAttribArray(position)
        GL.glVertexAttribPointer(position, 2, GL.GL_FLOAT, false, 0, vertices)
        GL.glUniform1i(GL.glGetUniformLocation(program, "frame"), 0)
    }

    private val transform = GL.glGetUniformLocation(program, "transform")
    private val controls = GL.glGetUniformLocation(program, "controls")

    fun draw(
        matrix: FloatArray,
        color: VideoColor,
    ) {
        GL.glUniformMatrix4fv(transform, 1, false, matrix, 0)
        GL.glUniform3f(controls, 100f / color.gamma, color.contrast / 100f, color.brightness / 100f)
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun attach(
        type: Int,
        source: String,
    ) {
        val shader = GL.glCreateShader(type)
        GL.glShaderSource(shader, source)
        GL.glCompileShader(shader)
        val status = IntArray(1)
        GL.glGetShaderiv(shader, GL.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GL.GL_TRUE) { GL.glGetShaderInfoLog(shader) }
        GL.glAttachShader(program, shader)
        GL.glDeleteShader(shader)
    }

    private companion object {
        const val VERTEX = """
            attribute vec2 position;
            uniform mat4 transform;
            varying vec2 uv;
            void main() {
                gl_Position = vec4(position, 0.0, 1.0);
                uv = (transform * vec4(position * 0.5 + 0.5, 0.0, 1.0)).xy;
            }
        """
        const val FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES frame;
            uniform vec3 controls;
            varying vec2 uv;
            void main() {
                vec3 rgb = clamp(texture2D(frame, uv).rgb, 0.0, 1.0);
                vec3 curved = pow(rgb, vec3(controls.x));
                vec3 tuned = (curved - 0.5) * controls.y + 0.5 + controls.z;
                gl_FragColor = vec4(clamp(tuned, 0.0, 1.0), 1.0);
            }
        """
    }
}
