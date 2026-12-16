package com.aistudio.codevideo.data

import kotlinx.serialization.Serializable

enum class AppTab(val route: String, val label: String, val title: String) {
    EDITOR("editor", "Editor", "Editor"),
    RENDER("render", "Render", "Render"),
    GALLERY("gallery", "Galeri", "Galeri"),
    SAVED("saved", "Simpan", "Tersimpan"),
    DOCS("docs", "Docs", "Dokumentasi"),
    SETTINGS("settings", "Setelan", "Setelan")
}

enum class AspectRatioOption(val value: String, val w: Int, val h: Int) {
    SQUARE("1:1", 1, 1),
    LANDSCAPE("16:9", 16, 9),
    PORTRAIT("9:16", 9, 16),
    FOUR_FIVE("4:5", 4, 5);

    companion object {
        fun fromValue(v: String): AspectRatioOption =
            entries.find { it.value == v } ?: SQUARE
    }
}

enum class QualityOption(val value: String, val label: String, val bitrateFactor: Float) {
    LOW("low", "Low", 0.55f),
    MEDIUM("medium", "Medium", 1.0f),
    HIGH("high", "High", 1.8f),
    ULTRA("ultra", "Ultra", 3.0f);

    companion object {
        fun fromValue(v: String): QualityOption =
            entries.find { it.value.equals(v, ignoreCase = true) } ?: MEDIUM
    }
}

@Serializable
data class RenderSettings(
    val size: Int = 720,
    val ratio: String = "1:1",
    val quality: String = "medium",
    val fps: Int = 30,
    val durationSec: Float = 5f,
    val customDuration: Boolean = false,
    val loopAudio: Boolean = false,
    val mainVolume: Float = 1f,
    val sfxVolume: Float = 1f,
    val followCodeConfig: Boolean = true
) {
    fun computeDimensions(): Pair<Int, Int> {
        val r = AspectRatioOption.fromValue(ratio)
        val rawW: Float
        val rawH: Float
        if (r.w >= r.h) {
            rawW = size.toFloat()
            rawH = size.toFloat() * r.h / r.w
        } else {
            rawH = size.toFloat()
            rawW = size.toFloat() * r.w / r.h
        }
        val evenW = (kotlin.math.round(rawW / 2f) * 2f).toInt().coerceAtLeast(2)
        val evenH = (kotlin.math.round(rawH / 2f) * 2f).toInt().coerceAtLeast(2)
        return evenW to evenH
    }

    val totalFrames: Int
        get() = kotlin.math.max(1, kotlin.math.round(durationSec * fps).toInt())
}

@Serializable
data class PropDef(
    val key: String,
    val label: String = key,
    val type: String = "text",
    val defaultString: String = "",
    val defaultNumber: Double = 0.0,
    val defaultBoolean: Boolean = false,
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null
)

sealed interface PropValue {
    data class TextVal(val value: String) : PropValue
    data class ColorVal(val hex: String) : PropValue
    data class NumberVal(val value: Double) : PropValue
    data class BoolVal(val value: Boolean) : PropValue
    data class ImageVal(val id: String, val name: String = "", val dataUrl: String = "") : PropValue
}

@Serializable
data class TimelineEvent(
    val t: Double,
    val n: String,
    val v: Double = 1.0
)

@Serializable
data class CodeConfig(
    val durasi: Float? = null,
    val rasio: String? = null,
    val resolusi: Int? = null,
    val kualitas: String? = null,
    val fps: Int? = null,
    val loopAudio: Boolean? = null,
    val volUtama: Float? = null,
    val volEfek: Float? = null
)

enum class LintLevel { ERROR, WARN, INFO }

data class LintIssue(
    val level: LintLevel,
    val line: Int? = null,
    val message: String
)

@Serializable
data class CaptionWord(
    val w: String,
    val start: Double,
    val end: Double
)

@Serializable
data class CaptionSegment(
    val start: Double,
    val end: Double,
    val text: String,
    val words: List<CaptionWord> = emptyList()
)

@Serializable
data class SavedComposition(
    val id: String,
    val name: String,
    val code: String,
    val updatedAt: Long,
    val settings: RenderSettings = RenderSettings()
)

@Serializable
enum class JobStatus { RUNNING, DONE, ERROR }

@Serializable
data class RenderJob(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val duration: Float,
    val hasAudio: Boolean,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val status: JobStatus = JobStatus.RUNNING,
    val frames: Int = 0,
    val totalFrames: Int = 0,
    val filePath: String? = null,
    val error: String? = null
)

data class GalleryVideo(
    val fileName: String,
    val filePath: String,
    val thumbPath: String?,
    val sizeBytes: Long,
    val modifiedAt: Long
)

data class MediaImage(
    val id: String,
    val name: String,
    val filePath: String,
    val sizeBytes: Long
)

data class AudioTrackInfo(
    val name: String,
    val filePath: String,
    val sizeBytes: Long,
    val durationSec: Float
)

data class SystemSnapshot(
    val ramUsedBytes: Long,
    val ramTotalBytes: Long,
    val ramAvailBytes: Long,
    val appUsedBytes: Long,
    val diskFreeBytes: Long,
    val diskTotalBytes: Long,
    val uptimeSec: Long
)

data class StorageStats(
    val videoCount: Int,
    val videoBytes: Long,
    val thumbCount: Int,
    val thumbBytes: Long,
    val tmpCount: Int,
    val tmpBytes: Long,
    val jobCount: Int,
    val diskFreeBytes: Long,
    val diskTotalBytes: Long
)

enum class SnackbarType { SUCCESS, ERROR, WARN, INFO }

data class SnackbarMessage(
    val id: Long,
    val message: String,
    val type: SnackbarType = SnackbarType.INFO
)

data class TemplateItem(
    val key: String,
    val label: String,
    val category: String,
    val code: String
)
