package com.example.tools

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

data class VideoMetadataInfo(
    val displayName: String,
    val durationMs: Long,
    val rotationDegrees: Int
) {
    val estimatedClipCount: Int
        get() = max(1, ceil(durationMs / 30_000.0).toInt())
}

data class SplitVideoClip(
    val partNumber: Int,
    val file: File,
    val durationMs: Long
)

object VideoSplitterHelper {

    private const val CLIP_TARGET_US = 30_000_000L
    private const val CLIP_KEYFRAME_CUT_US = 29_500_000L
    private const val DEFAULT_BUFFER_SIZE = 1024 * 1024

    suspend fun inspectVideo(context: Context, uri: Uri): VideoMetadataInfo? =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durationMs = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val rotation = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                val name = queryDisplayName(context, uri)
                VideoMetadataInfo(name, durationMs, rotation)
            } catch (_: Exception) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

    suspend fun splitVideoInto30SecClips(
        context: Context,
        uri: Uri,
        rotationDegrees: Int
    ): List<SplitVideoClip> = withContext(Dispatchers.IO) {
        val outputDir = File(context.cacheDir, "split_clips").apply {
            if (exists()) listFiles()?.forEach { it.delete() } else mkdirs()
        }

        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return@withContext emptyList()
        val fd = pfd.fileDescriptor

        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        val clips = mutableListOf<SplitVideoClip>()

        try {
            videoExtractor.setDataSource(fd)
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var videoFormat: MediaFormat? = null
            var audioFormat: MediaFormat? = null

            for (i in 0 until videoExtractor.trackCount) {
                val format = videoExtractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (videoTrackIndex == -1 && mime.startsWith("video/")) {
                    videoTrackIndex = i
                    videoFormat = format
                } else if (audioTrackIndex == -1 && mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                }
            }

            if (videoTrackIndex == -1 || videoFormat == null) {
                return@withContext emptyList()
            }

            videoExtractor.selectTrack(videoTrackIndex)
            if (audioTrackIndex != -1) {
                audioExtractor.setDataSource(fd)
                audioExtractor.selectTrack(audioTrackIndex)
            }

            val totalDurationUs = if (videoFormat.containsKey(MediaFormat.KEY_DURATION)) {
                videoFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }

            val maxVideoSize = if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                max(videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE), DEFAULT_BUFFER_SIZE)
            } else {
                DEFAULT_BUFFER_SIZE
            }
            val maxAudioSize = if (audioFormat != null && audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
            } else {
                0
            }
            val buffer = ByteBuffer.allocate(max(maxVideoSize, maxAudioSize))
            val bufferInfo = MediaCodec.BufferInfo()

            var nextStartUs = 0L
            var prevStartUs = -1L
            var partIndex = 1

            while (videoExtractor.sampleTrackIndex != -1) {
                videoExtractor.seekTo(nextStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                val actualStartUs = videoExtractor.sampleTime
                if (actualStartUs < 0L || actualStartUs <= prevStartUs) break
                prevStartUs = actualStartUs

                val outFile = File(outputDir, "WAPowerKit_Part_${partIndex}_${System.currentTimeMillis()}.mp4")
                val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                var muxerStarted = false
                var actualEndUs = actualStartUs
                var hitCutoff = false
                var lastVideoPtsUs = -1L

                try {
                    if (rotationDegrees != 0) {
                        muxer.setOrientationHint(rotationDegrees)
                    }
                    val muxVideoTrack = muxer.addTrack(videoFormat)
                    val muxAudioTrack = if (audioTrackIndex != -1 && audioFormat != null) {
                        muxer.addTrack(audioFormat)
                    } else {
                        -1
                    }
                    muxer.start()
                    muxerStarted = true

                    val remainingUs = if (totalDurationUs > actualStartUs) {
                        totalDurationUs - actualStartUs
                    } else {
                        Long.MAX_VALUE
                    }
                    val allowSplitCut = remainingUs > CLIP_TARGET_US + 1_000_000L

                    // Write Video Samples
                    while (true) {
                        val sampleSize = videoExtractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) {
                            break
                        }
                        val sampleTimeUs = videoExtractor.sampleTime
                        val isSync = (videoExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0

                        if (allowSplitCut &&
                            sampleTimeUs > actualStartUs &&
                            ((sampleTimeUs >= actualStartUs + CLIP_KEYFRAME_CUT_US && isSync) ||
                                sampleTimeUs >= actualStartUs + CLIP_TARGET_US + 5_000_000L)
                        ) {
                            nextStartUs = sampleTimeUs
                            actualEndUs = sampleTimeUs
                            hitCutoff = true
                            break
                        }

                        val relPtsUs = max(0L, sampleTimeUs - actualStartUs)
                        if (relPtsUs >= lastVideoPtsUs) {
                            bufferInfo.offset = 0
                            bufferInfo.size = sampleSize
                            bufferInfo.presentationTimeUs = relPtsUs
                            bufferInfo.flags = mapExtractorFlagsToCodecFlags(videoExtractor.sampleFlags)
                            muxer.writeSampleData(muxVideoTrack, buffer, bufferInfo)
                            lastVideoPtsUs = relPtsUs
                        }
                        actualEndUs = max(actualEndUs, sampleTimeUs)

                        if (!videoExtractor.advance()) {
                            break
                        }
                    }

                    // Write Matching Audio Samples
                    if (muxAudioTrack != -1) {
                        var lastAudioPtsUs = -1L
                        audioExtractor.seekTo(actualStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                        while (true) {
                            val aSize = audioExtractor.readSampleData(buffer, 0)
                            if (aSize < 0) break
                            val aTimeUs = audioExtractor.sampleTime
                            if (hitCutoff && aTimeUs >= actualEndUs) {
                                break
                            }
                            if (aTimeUs >= actualStartUs) {
                                val relAudioPtsUs = max(0L, aTimeUs - actualStartUs)
                                if (relAudioPtsUs > lastAudioPtsUs) {
                                    bufferInfo.offset = 0
                                    bufferInfo.size = aSize
                                    bufferInfo.presentationTimeUs = relAudioPtsUs
                                    bufferInfo.flags = mapExtractorFlagsToCodecFlags(audioExtractor.sampleFlags)
                                    muxer.writeSampleData(muxAudioTrack, buffer, bufferInfo)
                                    lastAudioPtsUs = relAudioPtsUs
                                }
                            }
                            if (!audioExtractor.advance()) break
                        }
                    }
                } finally {
                    if (muxerStarted) {
                        try {
                            muxer.stop()
                        } catch (_: Exception) {
                        }
                    }
                    try {
                        muxer.release()
                    } catch (_: Exception) {
                    }
                }

                val clipDurationMs = max(1000L, (actualEndUs - actualStartUs) / 1000L)
                if (outFile.exists() && outFile.length() > 0L) {
                    clips.add(SplitVideoClip(partIndex, outFile, clipDurationMs))
                }

                if (!hitCutoff) break
                partIndex++
            }
        } catch (_: Exception) {
            return@withContext emptyList()
        } finally {
            try {
                videoExtractor.release()
            } catch (_: Exception) {
            }
            try {
                audioExtractor.release()
            } catch (_: Exception) {
            }
            try {
                pfd.close()
            } catch (_: Exception) {
            }
        }

        clips
    }

    fun formatDuration(durationMs: Long): String {
        val totalSec = max(0L, durationMs / 1000L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }

    private fun mapExtractorFlagsToCodecFlags(sampleFlags: Int): Int {
        var flags = 0
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return flags
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: Exception) {
        }
        return "Selected Video.mp4"
    }
}
