package com.aistudio.codevideo.data

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Base64
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class StorageRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val prefs = context.getSharedPreferences("codevideo_prefs", Context.MODE_PRIVATE)

    val outputDir: File get() = File(context.filesDir, "output").apply { mkdirs() }
    val thumbsDir: File get() = File(context.filesDir, "thumbs").apply { mkdirs() }
    val tmpDir: File get() = File(context.filesDir, "tmp").apply { mkdirs() }
    val mediaDir: File get() = File(context.filesDir, "media").apply { mkdirs() }
    val exportsDir: File get() = File(context.filesDir, "exports").apply { mkdirs() }

    private val savedFile: File get() = File(context.filesDir, "saved_compositions.json")
    private val jobsFile: File get() = File(context.filesDir, "render_jobs.json")
    private val captionsFile: File get() = File(context.filesDir, "captions.json")

    // Draft
    fun loadDraftCode(): String = prefs.getString("draft_code", Templates.defaultTemplate.code) ?: Templates.defaultTemplate.code
    fun saveDraftCode(code: String) {
        prefs.edit().putString("draft_code", code).apply()
    }

    fun loadSettings(): RenderSettings {
        val raw = prefs.getString("render_settings", null) ?: return RenderSettings()
        return runCatching { json.decodeFromString<RenderSettings>(raw) }.getOrDefault(RenderSettings())
    }

    fun saveSettings(settings: RenderSettings) {
        prefs.edit().putString("render_settings", json.encodeToString(settings)).apply()
    }

    // Groq API key
    fun loadGroqKey(): String = prefs.getString("groq_api_key", "") ?: ""
    fun saveGroqKey(key: String) {
        prefs.edit().putString("groq_api_key", key.trim()).apply()
    }
    fun clearGroqKey() {
        prefs.edit().remove("groq_api_key").apply()
    }

    // Saved compositions
    fun loadSaved(): List<SavedComposition> {
        if (!savedFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<SavedComposition>>(savedFile.readText())
        }.getOrDefault(emptyList()).sortedByDescending { it.updatedAt }
    }

    fun saveSaved(list: List<SavedComposition>) {
        savedFile.writeText(json.encodeToString(list))
    }

    // Render jobs
    fun loadJobs(): List<RenderJob> {
        if (!jobsFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<RenderJob>>(jobsFile.readText())
        }.getOrDefault(emptyList()).sortedByDescending { it.startedAt }
    }

    fun saveJobs(list: List<RenderJob>) {
        jobsFile.writeText(json.encodeToString(list.take(40)))
    }

    // Captions
    fun loadCaptions(): List<CaptionSegment> {
        if (!captionsFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<CaptionSegment>>(captionsFile.readText())
        }.getOrDefault(emptyList())
    }

    fun saveCaptions(list: List<CaptionSegment>) {
        if (list.isEmpty()) captionsFile.delete()
        else captionsFile.writeText(json.encodeToString(list))
    }

    // Docs markdown from assets
    fun loadDocsMarkdown(): String = runCatching {
        context.assets.open("docs.md").bufferedReader().use { it.readText() }
    }.getOrDefault("# Code → Video\n\nDokumentasi tidak ditemukan.")

    // Gallery videos
    fun listGalleryVideos(): List<GalleryVideo> {
        val files = outputDir.listFiles { f -> f.isFile && f.extension.equals("mp4", ignoreCase = true) }
            ?: return emptyList()
        return files.map { f ->
            val thumb = File(thumbsDir, f.nameWithoutExtension + ".jpg")
            GalleryVideo(
                fileName = f.name,
                filePath = f.absolutePath,
                thumbPath = thumb.takeIf { it.exists() }?.absolutePath,
                sizeBytes = f.length(),
                modifiedAt = f.lastModified()
            )
        }.sortedByDescending { it.modifiedAt }
    }

    fun deleteVideo(fileName: String): Boolean {
        val f = File(outputDir, fileName)
        val thumb = File(thumbsDir, f.nameWithoutExtension + ".jpg")
        thumb.delete()
        return f.delete()
    }

    fun saveVideoToDeviceMovies(video: GalleryVideo): Result<Uri> = runCatching {
        val src = File(video.filePath)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, video.fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/CodeVideo")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Tidak dapat membuat file di Movies/CodeVideo")
        resolver.openOutputStream(uri)?.use { out ->
            src.inputStream().use { input -> input.copyTo(out) }
        } ?: error("Gagal menulis file video")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        uri
    }

    // Media images for image props
    fun listMediaImages(): List<MediaImage> {
        val files = mediaDir.listFiles { f -> f.isFile } ?: return emptyList()
        return files.map { f ->
            MediaImage(
                id = f.name,
                name = prefs.getString("media_name_${f.name}", f.name) ?: f.name,
                filePath = f.absolutePath,
                sizeBytes = f.length()
            )
        }.sortedByDescending { File(it.filePath).lastModified() }
    }

    fun importMediaImage(uri: Uri, displayName: String): Result<Pair<MediaImage, String>> = runCatching {
        val ext = displayName.substringAfterLast('.', "png").lowercase().takeIf { it in setOf("png", "jpg", "jpeg", "webp", "gif") } ?: "png"
        val id = "img_${System.currentTimeMillis()}.$ext"
        val dst = File(mediaDir, id)
        context.contentResolver.openInputStream(uri)?.use { input ->
            dst.outputStream().use { out -> input.copyTo(out) }
        } ?: error("Gagal membaca file gambar")
        prefs.edit().putString("media_name_$id", displayName).apply()
        val mime = when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> "image/png"
        }
        val bytes = dst.readBytes()
        val dataUrl = "data:$mime;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}"
        MediaImage(id, displayName, dst.absolutePath, dst.length()) to dataUrl
    }

    fun deleteMediaImage(id: String) {
        File(mediaDir, id).delete()
        prefs.edit().remove("media_name_$id").apply()
    }

    fun clearAllMediaImages(): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        mediaDir.listFiles()?.forEach { f ->
            if (f.isFile) {
                bytes += f.length()
                if (f.delete()) {
                    count++
                    prefs.edit().remove("media_name_${f.name}").apply()
                }
            }
        }
        return count to bytes
    }

    // Audio track
    fun importAudioTrack(uri: Uri, displayName: String): Result<AudioTrackInfo> = runCatching {
        val ext = displayName.substringAfterLast('.', "mp3").lowercase()
        val dst = File(tmpDir, "main_audio_${System.currentTimeMillis()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            dst.outputStream().use { out -> input.copyTo(out) }
        } ?: error("Gagal membaca file audio")
        val durationSec = runCatching {
            val retriever = android.media.MediaMetadataRetriever()
            retriever.setDataSource(dst.absolutePath)
            val ms = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            retriever.release()
            ms / 1000f
        }.getOrDefault(0f)
        AudioTrackInfo(displayName, dst.absolutePath, dst.length(), durationSec)
    }

    // System & Storage stats
    fun getSystemSnapshot(): SystemSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val rt = Runtime.getRuntime()
        val stat = StatFs(context.filesDir.absolutePath)
        return SystemSnapshot(
            ramUsedBytes = (mi.totalMem - mi.availMem).coerceAtLeast(0L),
            ramTotalBytes = mi.totalMem,
            ramAvailBytes = mi.availMem,
            appUsedBytes = rt.totalMemory() - rt.freeMemory(),
            diskFreeBytes = stat.availableBytes,
            diskTotalBytes = stat.totalBytes,
            uptimeSec = SystemClock.elapsedRealtime() / 1000L
        )
    }

    fun getStorageStats(): StorageStats {
        val videos = outputDir.listFiles { f -> f.isFile && f.extension.equals("mp4", true) } ?: emptyArray()
        val thumbs = thumbsDir.listFiles { f -> f.isFile } ?: emptyArray()
        val tmps = tmpDir.listFiles { f -> f.isFile } ?: emptyArray()
        val stat = StatFs(context.filesDir.absolutePath)
        return StorageStats(
            videoCount = videos.size,
            videoBytes = videos.sumOf { it.length() },
            thumbCount = thumbs.size,
            thumbBytes = thumbs.sumOf { it.length() },
            tmpCount = tmps.size,
            tmpBytes = tmps.sumOf { it.length() },
            jobCount = loadJobs().size,
            diskFreeBytes = stat.availableBytes,
            diskTotalBytes = stat.totalBytes
        )
    }

    fun clearTmp(): Pair<Int, Long> = deleteAllIn(tmpDir)
    fun clearVideos(olderThanDays: Int? = null): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        val cutoff = olderThanDays?.let { System.currentTimeMillis() - it * 86_400_000L }
        outputDir.listFiles()?.forEach { f ->
            if (f.isFile && (cutoff == null || f.lastModified() < cutoff)) {
                bytes += f.length()
                val t = File(thumbsDir, f.nameWithoutExtension + ".jpg")
                if (t.exists()) { bytes += t.length(); t.delete() }
                if (f.delete()) count++
            }
        }
        return count to bytes
    }
    fun clearJobs() { jobsFile.delete() }
    fun clearAllData(): Pair<Int, Long> {
        val (vc, vb) = clearVideos(null)
        val (tc, tb) = deleteAllIn(tmpDir)
        val (thc, thb) = deleteAllIn(thumbsDir)
        clearJobs()
        return (vc + tc + thc) to (vb + tb + thb)
    }

    private fun deleteAllIn(dir: File): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        dir.listFiles()?.forEach { f ->
            if (f.isFile) {
                bytes += f.length()
                if (f.delete()) count++
            }
        }
        return count to bytes
    }
}
