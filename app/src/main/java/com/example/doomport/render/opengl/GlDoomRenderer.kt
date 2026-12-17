package com.example.doomport.render.opengl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import com.example.doomport.render.SoftwareDoomRenderer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * OpenGL ES 3.0 presentation renderer that uploads the 320x200 DOOM framebuffer
 * to a GPU texture and renders it with aspect-ratio correction and optional CRT scanlines.
 */
class GlDoomRenderer(
    private val onSurfaceReady: () -> Unit = {},
    private val onFrameDraw: (IntBuffer) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile
    var preserveAspectRatio: Boolean = true

    @Volatile
    var enableScanlines: Boolean = false

    @Volatile
    var crispNearestFilter: Boolean = true

    private var programId = 0
    private var textureId = 0
    private var vaoId = 0
    private var scanlineUniform = -1
    private var viewWidth = 1280
    private var viewHeight = 720

    private val pixelBuffer: IntBuffer = ByteBuffer
        .allocateDirect(SoftwareDoomRenderer.WIDTH * SoftwareDoomRenderer.HEIGHT * 4)
        .order(ByteOrder.BIG_ENDIAN) // RGBA upload via GL_UNSIGNED_BYTE
        .asIntBuffer()

    private val quadVertices: FloatBuffer = ByteBuffer
        .allocateDirect(16 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(
                floatArrayOf(
                    // x, y, u, v
                    -1f,  1f, 0f, 0f,
                    -1f, -1f, 0f, 1f,
                     1f,  1f, 1f, 0f,
                     1f, -1f, 1f, 1f
                )
            )
            position(0)
        }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.03f, 0.03f, 0.04f, 1f)
        programId = compileProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        scanlineUniform = GLES30.glGetUniformLocation(programId, "uScanlines")

        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        textureId = tex[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            GLES30.GL_RGBA,
            SoftwareDoomRenderer.WIDTH,
            SoftwareDoomRenderer.HEIGHT,
            0,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            null
        )

        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        vaoId = vaos[0]
        GLES30.glBindVertexArray(vaoId)

        val vbos = IntArray(1)
        GLES30.glGenBuffers(1, vbos, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 16 * 4, quadVertices, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
        GLES30.glBindVertexArray(0)

        onSurfaceReady()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
    }

    override fun onDrawFrame(gl: GL10?) {
        pixelBuffer.clear()
        onFrameDraw(pixelBuffer)
        pixelBuffer.position(0)

        GLES30.glViewport(0, 0, viewWidth, viewHeight)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        if (preserveAspectRatio) {
            val targetAspect = 4f / 3f
            val screenAspect = viewWidth.toFloat() / viewHeight.toFloat()
            if (screenAspect > targetAspect) {
                val w = (viewHeight * targetAspect).toInt()
                val x = (viewWidth - w) / 2
                GLES30.glViewport(x, 0, w, viewHeight)
            } else {
                val h = (viewWidth / targetAspect).toInt()
                val y = (viewHeight - h) / 2
                GLES30.glViewport(0, y, viewWidth, h)
            }
        }

        GLES30.glUseProgram(programId)
        GLES30.glUniform1f(scanlineUniform, if (enableScanlines) 1f else 0f)

        val filter = if (crispNearestFilter) GLES30.GL_NEAREST else GLES30.GL_LINEAR
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, filter)
        GLES30.glTexSubImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            0,
            0,
            SoftwareDoomRenderer.WIDTH,
            SoftwareDoomRenderer.HEIGHT,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            pixelBuffer
        )

        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    private fun compileProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        return shader
    }

    companion object {
        private const val VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec2 aPos;
            layout(location = 1) in vec2 aTexCoord;
            out vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vTexCoord = aTexCoord;
            }
        """

        private const val FRAGMENT_SHADER = """#version 300 es
            precision mediump float;
            in vec2 vTexCoord;
            uniform sampler2D uTexture;
            uniform float uScanlines;
            out vec4 fragColor;
            void main() {
                vec4 c = texture(uTexture, vTexCoord);
                if (uScanlines > 0.5) {
                    float line = sin(vTexCoord.y * 200.0 * 3.14159 * 2.0);
                    c.rgb *= (0.88 + 0.12 * line);
                }
                fragColor = vec4(c.rgb, 1.0);
            }
        """

        fun argbToRgbaArray(argb: IntArray, dst: IntBuffer) {
            for (i in argb.indices) {
                val c = argb[i]
                // ARGB -> RGBA for BIG_ENDIAN IntBuffer uploaded as GL_UNSIGNED_BYTE
                val rgba = (c shl 8) or ((c ushr 24) and 0xFF)
                dst.put(rgba)
            }
        }
    }
}
