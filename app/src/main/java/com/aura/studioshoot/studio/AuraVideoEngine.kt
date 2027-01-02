package com.aura.studioshoot.studio

import android.content.ContentValues
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import androidx.annotation.Keep
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.TimeUnit

@Keep
object AuraVideoEngine {

    /**
     * Memproses video mentah (staging file) menggunakan shader GPU AuraVideoShader
     * lalu menyimpan hasil akhirnya ke Galeri (MediaStore).
     */
    fun masterAndExportToGallery(
        context: Context,
        inputFile: File,
        outputFileName: String,
        recipe: StudioRecipe,
        onProgress: (Float) -> Unit = {}
    ): Result<Uri> = runCatching {
        val tempOut = File(context.cacheDir, "aura_vid_out_${System.currentTimeMillis()}.mp4")
        try {
            transcodeWithShader(inputFile, tempOut, recipe, onProgress)
            saveVideoToMediaStore(context, tempOut, outputFileName)
        } finally {
            if (tempOut.exists()) tempOut.delete()
        }
    }

    private fun transcodeWithShader(
        inputFile: File,
        outputFile: File,
        recipe: StudioRecipe,
        onProgress: (Float) -> Unit
    ) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var eglState: EglEncoderState? = null
        var decoderSurface: Surface? = null
        var surfaceTexture: SurfaceTexture? = null

        try {
            videoExtractor.setDataSource(inputFile.absolutePath)
            val videoTrackIdx = selectTrack(videoExtractor, "video/")
                ?: throw IllegalStateException("Track video tidak ditemukan")
            videoExtractor.selectTrack(videoTrackIdx)
            val inputFormat = videoExtractor.getTrackFormat(videoTrackIdx)

            val width = inputFormat.getInteger(MediaFormat.KEY_WIDTH)
            val height = inputFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            } else 1L
            val rotation = if (inputFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                inputFormat.getInteger(MediaFormat.KEY_ROTATION)
            } else 0
            val fps = if (inputFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(15, 60)
            } else 30
            val bitrate = if (inputFormat.containsKey(MediaFormat.KEY_BIT_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_BIT_RATE).coerceAtLeast(8_000_000)
            } else {
                (width.toLong() * height.toLong() * fps * 0.14).toInt().coerceIn(8_000_000, 50_000_000)
            }

            // Siapkan encoder hardware H.264
            val outFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(outFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            val encoderInputSurface = encoder.createInputSurface()
            encoder.start()

            // Inisialisasi OpenGL ES (EGL14) + AuraVideoShader
            eglState = EglEncoderState(encoderInputSurface, width, height)
            eglState.makeCurrent()
            val renderer = ShaderRenderer(recipe)
            renderer.init()

            surfaceTexture = SurfaceTexture(renderer.textureId).apply {
                setDefaultBufferSize(width, height)
            }
            val frameSync = FrameSync(surfaceTexture)
            surfaceTexture.setOnFrameAvailableListener(frameSync)
            decoderSurface = Surface(surfaceTexture)

            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("MIME video tidak valid")
            decoder = MediaCodec.createDecoderByType(mime).apply {
                configure(inputFormat, decoderSurface, null, 0)
                start()
            }

            // Siapkan track audio (pass-through tanpa re-encode)
            audioExtractor.setDataSource(inputFile.absolutePath)
            val audioTrackIdx = selectTrack(audioExtractor, "audio/")
            var audioFormat: MediaFormat? = null
            if (audioTrackIdx != null) {
                audioExtractor.selectTrack(audioTrackIdx)
                audioFormat = audioExtractor.getTrackFormat(audioTrackIdx)
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer.setOrientationHint(rotation)

            var muxerVideoTrack = -1
            var muxerAudioTrack = -1
            var muxerStarted = false

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var decoderDone = false
            var encoderDone = false
            val stMatrix = FloatArray(16)

            while (!encoderDone) {
                // 1. Suplai frame terkompresi ke decoder
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx) ?: continue
                        val sampleSize = videoExtractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(
                                inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(
                                inIdx, 0, sampleSize, videoExtractor.sampleTime, 0
                            )
                            videoExtractor.advance()
                        }
                    }
                }

                // 2. Ambil frame hasil decode -> render lewat Shader GPU -> kirim ke Encoder
                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (outIdx >= 0) {
                        val doRender = bufferInfo.size != 0
                        val eos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        decoder.releaseOutputBuffer(outIdx, doRender)
                        if (doRender) {
                            frameSync.awaitNewImage()
                            surfaceTexture.updateTexImage()
                            surfaceTexture.getTransformMatrix(stMatrix)
                            renderer.drawFrame(stMatrix)
                            eglState.setPresentationTime(bufferInfo.presentationTimeUs * 1000L)
                            eglState.swapBuffers()
                            onProgress((bufferInfo.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 0.95f))
                        }
                        if (eos) {
                            decoderDone = true
                            encoder.signalEndOfInputStream()
                        }
                    }
                }

                // 3. Kuras output terkompresi dari encoder ke muxer
                var drainEncoder = true
                while (drainEncoder) {
                    val encIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        encIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> drainEncoder = false
                        encIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("Format encoder berubah")
                            muxerVideoTrack = muxer.addTrack(encoder.outputFormat)
                            if (audioFormat != null) {
                                muxerAudioTrack = muxer.addTrack(audioFormat)
                            }
                            muxer.start()
                            muxerStarted = true
                        }
                        encIdx >= 0 -> {
                            val encData = encoder.getOutputBuffer(encIdx)
                            if (encData != null && muxerStarted && bufferInfo.size > 0 &&
                                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                            ) {
                                encData.position(bufferInfo.offset)
                                encData.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(muxerVideoTrack, encData, bufferInfo)
                            }
                            val eos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            encoder.releaseOutputBuffer(encIdx, false)
                            if (eos) {
                                encoderDone = true
                                drainEncoder = false
                            }
                        }
                    }
                }
            }

            // 4. Salin seluruh track audio asli (pass-through)
            if (muxerStarted && muxerAudioTrack >= 0) {
                val maxBufSize = audioFormat?.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) ?: (256 * 1024)
                val audioBuf = ByteBuffer.allocate(maxBufSize.coerceAtLeast(64 * 1024))
                val audioInfo = MediaCodec.BufferInfo()
                while (true) {
                    val size = audioExtractor.readSampleData(audioBuf, 0)
                    if (size < 0) break
                    audioInfo.offset = 0
                    audioInfo.size = size
                    audioInfo.presentationTimeUs = audioExtractor.sampleTime
                    audioInfo.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(muxerAudioTrack, audioBuf, audioInfo)
                    audioExtractor.advance()
                }
            }

            onProgress(1f)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { decoderSurface?.release() }
            runCatching { surfaceTexture?.release() }
            runCatching { eglState?.release() }
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }
    }

    private fun selectTrack(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(mimePrefix)) return i
        }
        return null
    }

    private fun saveVideoToMediaStore(context: Context, file: File, fileName: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DCIM}/AuraStudioShoot/Video"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Gagal membuat entri MediaStore video")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { inp -> inp.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            return uri
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    }

    private class FrameSync(
        @Suppress("unused") private val st: SurfaceTexture
    ) : SurfaceTexture.OnFrameAvailableListener {
        private val lock = Object()
        private var frameAvailable = false

        override fun onFrameAvailable(surfaceTexture: SurfaceTexture?) {
            synchronized(lock) {
                frameAvailable = true
                lock.notifyAll()
            }
        }

        fun awaitNewImage() {
            val timeoutMs = 2500L
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
            synchronized(lock) {
                while (!frameAvailable) {
                    val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                    if (remainingMs <= 0L) break
                    lock.wait(remainingMs)
                }
                frameAvailable = false
            }
        }
    }

    private class EglEncoderState(
        private val surface: Surface,
        private val width: Int,
        private val height: Int
    ) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        init {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            EGL14.eglInitialize(eglDisplay, version, 0, version, 1)

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142, 1, // EGL_RECORDABLE_ANDROID
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, configs.size, numConfigs, 0)

            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0)

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, surfaceAttribs, 0)
        }

        fun makeCurrent() {
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
            GLES20.glViewport(0, 0, width, height)
        }

        fun setPresentationTime(nsecs: Long) {
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, nsecs)
        }

        fun swapBuffers() {
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        fun release() {
            if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglReleaseThread()
                EGL14.eglTerminate(eglDisplay)
            }
            surface.release()
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglContext = EGL14.EGL_NO_CONTEXT
            eglSurface = EGL14.EGL_NO_SURFACE
        }
    }

    private class ShaderRenderer(private val recipe: StudioRecipe) {
        private val quadData = floatArrayOf(
            // X, Y, Z, U, V
            -1f, -1f, 0f, 0f, 0f,
             1f, -1f, 0f, 1f, 0f,
            -1f,  1f, 0f, 0f, 1f,
             1f,  1f, 0f, 1f, 1f
        )
        private val vertexBuffer: FloatBuffer =
            ByteBuffer.allocateDirect(quadData.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(quadData)
                    position(0)
                }

        private var program = 0
        private var aPositionHandle = 0
        private var aTextureHandle = 0
        private var uSTMatrixHandle = 0
        var textureId = 0
            private set

        fun init() {
            val vShader = compileShader(GLES20.GL_VERTEX_SHADER, AuraVideoShader.VERTEX_SHADER)
            val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, AuraVideoShader.FRAGMENT_SHADER)
            program = GLES20.glCreateProgram().also {
                GLES20.glAttachShader(it, vShader)
                GLES20.glAttachShader(it, fShader)
                GLES20.glLinkProgram(it)
            }
            aPositionHandle = GLES20.glGetAttribLocation(program, "aPosition")
            aTextureHandle = GLES20.glGetAttribLocation(program, "aTextureCoord")
            uSTMatrixHandle = GLES20.glGetUniformLocation(program, "uSTMatrix")

            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            textureId = textures[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
            GLES20.glTexParameterf(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR.toFloat())
            GLES20.glTexParameterf(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR.toFloat())
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }

        fun drawFrame(stMatrix: FloatArray) {
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUseProgram(program)

            vertexBuffer.position(0)
            GLES20.glVertexAttribPointer(aPositionHandle, 3, GLES20.GL_FLOAT, false, 20, vertexBuffer)
            GLES20.glEnableVertexAttribArray(aPositionHandle)

            vertexBuffer.position(3)
            GLES20.glVertexAttribPointer(aTextureHandle, 2, GLES20.GL_FLOAT, false, 20, vertexBuffer)
            GLES20.glEnableVertexAttribArray(aTextureHandle)

            GLES20.glUniformMatrix4fv(uSTMatrixHandle, 1, false, stMatrix, 0)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uExposure"), recipe.exposure)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uContrast"), recipe.contrast)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uHighlights"), recipe.highlights)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uShadows"), recipe.shadows)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uTemperature"), recipe.temperature)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uTint"), recipe.tint)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uVibrance"), recipe.vibrance)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSaturation"), recipe.saturation)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uVignette"), recipe.vignette)
            GLES20.glUniform1f(
                GLES20.glGetUniformLocation(program, "uMonochrome"),
                if (recipe.monochrome) 1f else 0f
            )

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        private fun compileShader(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            return shader
        }
    }
}
