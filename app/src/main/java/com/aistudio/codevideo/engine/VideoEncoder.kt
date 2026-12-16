package com.aistudio.codevideo.engine

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileOutputStream

object VideoEncoder {
    private const val MIME_TYPE = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val TIMEOUT_US = 10_000L

    fun encodeFramesToMp4(
        outputFile: File,
        thumbFile: File?,
        width: Int,
        height: Int,
        fps: Int,
        totalFrames: Int,
        bitrateBps: Int,
        frameProvider: (frameIndex: Int) -> Bitmap?,
        onProgress: (frameIndex: Int) -> Unit,
        isCancelled: () -> Boolean
    ): Result<File> {
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1

        return try {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            val evenW = (width / 2) * 2
            val evenH = (height / 2) * 2
            val format = MediaFormat.createVideoFormat(MIME_TYPE, evenW, evenH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            codec = MediaCodec.createEncoderByType(MIME_TYPE)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val bufferInfo = MediaCodec.BufferInfo()
            val argb = IntArray(evenW * evenH)
            val frameDurationUs = 1_000_000L / fps.coerceAtLeast(1)

            fun drain(endOfStream: Boolean) {
                while (true) {
                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("Format changed twice")
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                bufferInfo.size = 0
                            }
                            if (bufferInfo.size > 0 && muxerStarted && outBuf != null) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        }
                    }
                }
            }

            for (i in 0 until totalFrames) {
                if (isCancelled()) throw InterruptedException("Render dibatalkan")
                val rawBmp = frameProvider(i) ?: throw IllegalStateException("Gagal menangkap frame #$i")
                val scaled = if (rawBmp.width != evenW || rawBmp.height != evenH) {
                    Bitmap.createScaledBitmap(rawBmp, evenW, evenH, true).also {
                        if (it !== rawBmp) rawBmp.recycle()
                    }
                } else rawBmp

                // Save thumbnail from first useful frame
                if (thumbFile != null && (i == 0 || i == totalFrames / 4)) {
                    runCatching {
                        thumbFile.parentFile?.mkdirs()
                        FileOutputStream(thumbFile).use { fos ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                        }
                    }
                }

                scaled.getPixels(argb, 0, evenW, 0, 0, evenW, evenH)
                scaled.recycle()

                val inIdx = codec.dequeueInputBuffer(TIMEOUT_US * 4)
                if (inIdx >= 0) {
                    val image = codec.getInputImage(inIdx)
                    if (image != null) {
                        fillYuv420Image(image, argb, evenW, evenH)
                    } else {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val yuv = argbToNv12(argb, evenW, evenH)
                            inBuf.clear()
                            inBuf.put(yuv, 0, yuv.size.coerceAtMost(inBuf.remaining()))
                        }
                    }
                    codec.queueInputBuffer(
                        inIdx,
                        0,
                        evenW * evenH * 3 / 2,
                        i * frameDurationUs,
                        0
                    )
                }
                drain(false)
                onProgress(i + 1)
            }

            val eosIdx = codec.dequeueInputBuffer(TIMEOUT_US * 5)
            if (eosIdx >= 0) {
                codec.queueInputBuffer(eosIdx, 0, 0, totalFrames * frameDurationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drain(true)

            Result.success(outputFile)
        } catch (t: Throwable) {
            runCatching { if (outputFile.exists()) outputFile.delete() }
            runCatching { if (thumbFile?.exists() == true) thumbFile.delete() }
            Result.failure(t)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun fillYuv420Image(image: android.media.Image, argb: IntArray, width: Int, height: Int) {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixStride = vPlane.pixelStride

        for (y in 0 until height) {
            for (x in 0 until width) {
                val c = argb[y * width + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val yy = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                yBuf.put(y * yRowStride + x * yPixStride, yy.toByte())

                if ((y and 1) == 0 && (x and 1) == 0) {
                    val uu = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val vv = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val cy = y shr 1
                    val cx = x shr 1
                    uBuf.put(cy * uRowStride + cx * uPixStride, uu.toByte())
                    vBuf.put(cy * vRowStride + cx * vPixStride, vv.toByte())
                }
            }
        }
    }

    private fun argbToNv12(argb: IntArray, width: Int, height: Int): ByteArray {
        val frameSize = width * height
        val yuv = ByteArray(frameSize * 3 / 2)
        var yIndex = 0
        var uvIndex = frameSize

        for (j in 0 until height) {
            for (i in 0 until width) {
                val c = argb[j * width + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yuv[yIndex++] = y.coerceIn(0, 255).toByte()

                if ((j and 1) == 0 && (i and 1) == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    yuv[uvIndex++] = u.coerceIn(0, 255).toByte()
                    yuv[uvIndex++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return yuv
    }
}
