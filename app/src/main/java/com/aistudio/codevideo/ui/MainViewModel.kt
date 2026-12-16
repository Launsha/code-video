package com.aistudio.codevideo.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.WebView
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aistudio.codevideo.data.*
import com.aistudio.codevideo.engine.CodeParser
import com.aistudio.codevideo.engine.SoundCatalog
import com.aistudio.codevideo.engine.VideoEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume

data class MainUiState(
    val activeTab: AppTab = AppTab.EDITOR,
    val selectedTemplateKey: String = Templates.defaultTemplate.key,
    val code: String = Templates.defaultTemplate.code,
    val propDefs: List<PropDef> = emptyList(),
    val propValues: Map<String, PropValue> = emptyMap(),
    val lintIssues: List<LintIssue> = emptyList(),
    val lintRan: Boolean = false,
    val codeConfig: CodeConfig? = null,
    val configError: String? = null,
    val timelineEvents: List<TimelineEvent> = emptyList(),
    val timelineError: String? = null,
    val settings: RenderSettings = RenderSettings(),
    val isPreviewPlaying: Boolean = false,
    val isRendering: Boolean = false,
    val renderProgress: Float = 0f,
    val renderProgressText: String = "",
    val renderJobs: List<RenderJob> = emptyList(),
    val audioTrack: AudioTrackInfo? = null,
    val captions: List<CaptionSegment> = emptyList(),
    val playingSfxName: String? = null,
    val sfxQuery: String = "",
    val galleryVideos: List<GalleryVideo> = emptyList(),
    val activeGalleryVideoPath: String? = null,
    val savedCompositions: List<SavedComposition> = emptyList(),
    val docsMarkdown: String = "",
    val groqKey: String = "",
    val mediaImages: List<MediaImage> = emptyList(),
    val systemSnapshot: SystemSnapshot? = null,
    val systemExpanded: Boolean = false,
    val storageStats: StorageStats? = null,
    val snackbar: SnackbarMessage? = null
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = StorageRepository(app)
    private val json = Json { ignoreUnknownKeys = true }

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var draftSaveJob: Job? = null
    private var renderJob: Job? = null
    private var sysPollJob: Job? = null
    private var snackbarJob: Job? = null
    @Volatile private var cancelRenderFlag = false
    private var activeWebView: WebView? = null

    init {
        val initialCode = repo.loadDraftCode()
        val initialSettings = repo.loadSettings()
        val props = CodeParser.parseProps(initialCode)
        val propVals = CodeParser.defaultPropValues(props)
        val (cfg, cfgErr) = CodeParser.parseConfig(initialCode)
        val (tl, tlErr) = CodeParser.parseTimeline(initialCode)
        val matchedTpl = Templates.all.find { it.code.trim() == initialCode.trim() }?.key ?: Templates.defaultTemplate.key

        _uiState.value = MainUiState(
            selectedTemplateKey = matchedTpl,
            code = initialCode,
            propDefs = props,
            propValues = propVals,
            codeConfig = cfg,
            configError = cfgErr,
            timelineEvents = tl,
            timelineError = tlErr,
            settings = applyConfigIfEnabled(initialSettings, cfg),
            renderJobs = repo.loadJobs(),
            captions = repo.loadCaptions(),
            galleryVideos = repo.listGalleryVideos(),
            savedCompositions = repo.loadSaved(),
            docsMarkdown = repo.loadDocsMarkdown(),
            groqKey = repo.loadGroqKey(),
            mediaImages = repo.listMediaImages(),
            systemSnapshot = repo.getSystemSnapshot(),
            storageStats = repo.getStorageStats()
        )
    }

    fun attachWebView(webView: WebView?) {
        activeWebView = webView
    }

    fun showTab(tab: AppTab) {
        val prev = _uiState.value.activeTab
        if (prev == AppTab.GALLERY && tab != AppTab.GALLERY) {
            _uiState.update { it.copy(activeGalleryVideoPath = null) }
        }
        _uiState.update { it.copy(activeTab = tab) }
        when (tab) {
            AppTab.GALLERY -> refreshGallery()
            AppTab.SAVED -> refreshSaved()
            AppTab.SETTINGS -> refreshStorageAndMedia()
            AppTab.RENDER -> {
                refreshSystem()
                if (_uiState.value.systemExpanded) startSysPolling()
            }
            else -> stopSysPolling()
        }
    }

    fun selectTemplate(key: String) {
        val tpl = Templates.all.find { it.key == key } ?: return
        _uiState.update { it.copy(selectedTemplateKey = key) }
        updateCode(tpl.code, resetProps = true)
        showToast("Template \"${tpl.label}\" dimuat", SnackbarType.INFO)
    }

    fun resetToDefaultTemplate() {
        val tpl = Templates.all.find { it.key == _uiState.value.selectedTemplateKey } ?: Templates.defaultTemplate
        updateCode(tpl.code, resetProps = true)
        showToast("Kode direset ke template", SnackbarType.INFO)
    }

    fun updateCode(newCode: String, resetProps: Boolean = false) {
        val defs = CodeParser.parseProps(newCode)
        val existingVals = if (resetProps) emptyMap() else _uiState.value.propValues
        val vals = CodeParser.defaultPropValues(defs, existingVals)
        val (cfg, cfgErr) = CodeParser.parseConfig(newCode)
        val (tl, tlErr) = CodeParser.parseTimeline(newCode)
        val nextSettings = applyConfigIfEnabled(_uiState.value.settings, cfg)

        _uiState.update {
            it.copy(
                code = newCode,
                propDefs = defs,
                propValues = vals,
                codeConfig = cfg,
                configError = cfgErr,
                timelineEvents = tl,
                timelineError = tlErr,
                settings = nextSettings
            )
        }
        scheduleDraftSave()
        pushToWebView()
    }

    fun updatePropValue(key: String, value: PropValue) {
        _uiState.update { s ->
            s.copy(propValues = s.propValues.toMutableMap().apply { put(key, value) })
        }
        pushToWebView()
    }

    fun resetPropsToDefault() {
        val vals = CodeParser.defaultPropValues(_uiState.value.propDefs, emptyMap())
        _uiState.update { it.copy(propValues = vals) }
        pushToWebView()
        showToast("Props dikembalikan ke default", SnackbarType.INFO)
    }

    fun runLint(): List<LintIssue> {
        val s = _uiState.value
        val issues = CodeParser.lintStatic(s.code, s.settings.durationSec)
        _uiState.update { it.copy(lintIssues = issues, lintRan = true) }
        val errs = issues.count { it.level == LintLevel.ERROR }
        val warns = issues.count { it.level == LintLevel.WARN }
        when {
            errs > 0 -> showToast("Ditemukan $errs error dan $warns peringatan", SnackbarType.ERROR)
            warns > 0 -> showToast("Tidak ada error ($warns peringatan)", SnackbarType.WARN)
            else -> showToast("Kode bersih! Tidak ada masalah ditemukan.", SnackbarType.SUCCESS)
        }
        return issues
    }

    fun updateSettings(transform: (RenderSettings) -> RenderSettings) {
        val next = transform(_uiState.value.settings)
        _uiState.update { it.copy(settings = next) }
        repo.saveSettings(next)
        pushToWebView()
    }

    fun toggleFollowCodeConfig(enabled: Boolean) {
        val base = _uiState.value.settings.copy(followCodeConfig = enabled)
        val next = if (enabled) applyConfigIfEnabled(base, _uiState.value.codeConfig) else base
        _uiState.update { it.copy(settings = next) }
        repo.saveSettings(next)
        pushToWebView()
    }

    private fun applyConfigIfEnabled(base: RenderSettings, cfg: CodeConfig?): RenderSettings {
        if (!base.followCodeConfig || cfg == null) return base
        return base.copy(
            durationSec = cfg.durasi ?: base.durationSec,
            ratio = cfg.rasio ?: base.ratio,
            size = cfg.resolusi ?: base.size,
            quality = cfg.kualitas ?: base.quality,
            fps = cfg.fps ?: base.fps,
            loopAudio = cfg.loopAudio ?: base.loopAudio,
            mainVolume = cfg.volUtama ?: base.mainVolume,
            sfxVolume = cfg.volEfek ?: base.sfxVolume
        )
    }

    private fun scheduleDraftSave() {
        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch {
            delay(500)
            repo.saveDraftCode(_uiState.value.code)
        }
    }

    // WebView Canvas Bridge
    fun propsJson(): String = CodeParser.propsToJsonObject(_uiState.value.propValues).toString()
    fun captionsJson(): String = json.encodeToString(_uiState.value.captions)

    fun pushToWebView() {
        val wv = activeWebView ?: return
        val s = _uiState.value
        val (w, h) = s.settings.computeDimensions()
        val previewScale = if (maxOf(w, h) > 720) 720f / maxOf(w, h) else 1f
        val pw = (w * previewScale).toInt().coerceAtLeast(2) / 2 * 2
        val ph = (h * previewScale).toInt().coerceAtLeast(2) / 2 * 2

        val codeLit = json.encodeToString(s.code)
        val propsLit = json.encodeToString(propsJson())
        val capsLit = json.encodeToString(captionsJson())
        wv.post {
            wv.evaluateJavascript("window.cvSetup($codeLit, $propsLit, $capsLit, $pw, $ph, ${s.settings.durationSec});", null)
        }
    }

    fun togglePreview() {
        val wv = activeWebView ?: run {
            showToast("Canvas preview belum siap", SnackbarType.WARN)
            return
        }
        val play = !_uiState.value.isPreviewPlaying
        _uiState.update { it.copy(isPreviewPlaying = play) }
        if (play) {
            pushToWebView()
            wv.post { wv.evaluateJavascript("window.cvPlay();", null) }
        } else {
            wv.post { wv.evaluateJavascript("window.cvStop();", null) }
        }
    }

    fun stopPreview() {
        if (!_uiState.value.isPreviewPlaying) return
        _uiState.update { it.copy(isPreviewPlaying = false) }
        activeWebView?.post { activeWebView?.evaluateJavascript("window.cvStop();", null) }
    }

    fun startRender() {
        val s = _uiState.value
        if (s.isRendering) return
        val wv = activeWebView ?: run {
            showToast("Canvas belum siap untuk render", SnackbarType.ERROR)
            return
        }

        // Run quick static lint first
        val issues = CodeParser.lintStatic(s.code, s.settings.durationSec)
        _uiState.update { it.copy(lintIssues = issues, lintRan = true) }
        if (issues.any { it.level == LintLevel.ERROR }) {
            showToast("Perbaiki error di Cek kode sebelum render", SnackbarType.ERROR)
            return
        }

        stopPreview()
        cancelRenderFlag = false

        val (w, h) = s.settings.computeDimensions()
        val fps = s.settings.fps
        val dur = s.settings.durationSec.coerceAtLeast(0.5f)
        val totalFrames = s.settings.totalFrames
        val quality = QualityOption.fromValue(s.settings.quality)
        val bitrate = (w * h * fps * 0.08f * quality.bitrateFactor).toInt().coerceIn(500_000, 18_000_000)

        val jobId = "vid_${System.currentTimeMillis()}"
        val outFile = File(repo.outputDir, "$jobId.mp4")
        val thumbFile = File(repo.thumbsDir, "$jobId.jpg")
        val tplName = Templates.all.find { it.key == s.selectedTemplateKey }?.label ?: "Komposisi"

        val newJob = RenderJob(
            id = jobId,
            name = "$tplName (${w}×${h})",
            width = w,
            height = h,
            fps = fps,
            duration = dur,
            hasAudio = s.audioTrack != null || s.timelineEvents.isNotEmpty(),
            startedAt = System.currentTimeMillis(),
            status = JobStatus.RUNNING,
            frames = 0,
            totalFrames = totalFrames
        )

        val updatedJobs = listOf(newJob) + s.renderJobs
        repo.saveJobs(updatedJobs)
        _uiState.update {
            it.copy(
                isRendering = true,
                renderProgress = 0f,
                renderProgressText = "Menyiapkan canvas ${w}×${h}...",
                renderJobs = updatedJobs
            )
        }

        renderJob = viewModelScope.launch {
            // Setup canvas at target render resolution (capped at 1280 longest side for WebView memory stability on mobile)
            val renderScale = if (maxOf(w, h) > 1280) 1280f / maxOf(w, h) else 1f
            val cw = ((w * renderScale).toInt() / 2 * 2).coerceAtLeast(2)
            val ch = ((h * renderScale).toInt() / 2 * 2).coerceAtLeast(2)
            val codeLit = json.encodeToString(s.code)
            val propsLit = json.encodeToString(propsJson())
            val capsLit = json.encodeToString(captionsJson())
            evalJsSuspend(wv, "window.cvSetup($codeLit, $propsLit, $capsLit, $cw, $ch, $dur);")

            val result = withContext(Dispatchers.Default) {
                VideoEncoder.encodeFramesToMp4(
                    outputFile = outFile,
                    thumbFile = thumbFile,
                    width = cw,
                    height = ch,
                    fps = fps,
                    totalFrames = totalFrames,
                    bitrateBps = bitrate,
                    frameProvider = { frameIdx ->
                        val t = frameIdx.toDouble() / fps.toDouble()
                        val dataUrl = kotlinx.coroutines.runBlocking(Dispatchers.Main) {
                            evalJsSuspend(wv, "window.cvDrawAndCapture($t);")
                        }.trim('"')
                        if (dataUrl.startsWith("data:image")) {
                            val b64 = dataUrl.substringAfter("base64,", "")
                            val bytes = Base64.decode(b64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        } else null
                    },
                    onProgress = { doneFrames ->
                        val pct = doneFrames.toFloat() / totalFrames.toFloat()
                        _uiState.update { state ->
                            state.copy(
                                renderProgress = pct,
                                renderProgressText = "Merender frame $doneFrames / $totalFrames",
                                renderJobs = state.renderJobs.map { j ->
                                    if (j.id == jobId) j.copy(frames = doneFrames) else j
                                }
                            )
                        }
                    },
                    isCancelled = { cancelRenderFlag }
                )
            }

            result.fold(
                onSuccess = { file ->
                    val doneJobs = _uiState.value.renderJobs.map { j ->
                        if (j.id == jobId) j.copy(
                            status = JobStatus.DONE,
                            frames = totalFrames,
                            finishedAt = System.currentTimeMillis(),
                            filePath = file.absolutePath
                        ) else j
                    }
                    repo.saveJobs(doneJobs)
                    _uiState.update {
                        it.copy(
                            isRendering = false,
                            renderProgress = 1f,
                            renderProgressText = "Selesai!",
                            renderJobs = doneJobs,
                            galleryVideos = repo.listGalleryVideos()
                        )
                    }
                    showToast("Render selesai! Membuka Galeri...", SnackbarType.SUCCESS)
                    delay(600)
                    showTab(AppTab.GALLERY)
                },
                onFailure = { err ->
                    val msg = if (cancelRenderFlag) "Render dibatalkan" else (err.message ?: "Render gagal")
                    val errJobs = _uiState.value.renderJobs.map { j ->
                        if (j.id == jobId) j.copy(
                            status = JobStatus.ERROR,
                            finishedAt = System.currentTimeMillis(),
                            error = msg
                        ) else j
                    }
                    repo.saveJobs(errJobs)
                    _uiState.update {
                        it.copy(
                            isRendering = false,
                            renderProgressText = msg,
                            renderJobs = errJobs
                        )
                    }
                    showToast(msg, if (cancelRenderFlag) SnackbarType.WARN else SnackbarType.ERROR)
                }
            )
            pushToWebView()
        }
    }

    fun stopRender() {
        cancelRenderFlag = true
    }

    fun removeJob(id: String) {
        val next = _uiState.value.renderJobs.filterNot { it.id == id }
        repo.saveJobs(next)
        _uiState.update { it.copy(renderJobs = next) }
    }

    fun dismissCompletedJobs() {
        val next = _uiState.value.renderJobs.filter { it.status == JobStatus.RUNNING }
        repo.saveJobs(next)
        _uiState.update { it.copy(renderJobs = next) }
    }

    private suspend fun evalJsSuspend(wv: WebView, script: String): String =
        suspendCancellableCoroutine { cont ->
            wv.post {
                wv.evaluateJavascript(script) { result ->
                    if (cont.isActive) cont.resume(result ?: "")
                }
            }
        }

    // Sound effects
    fun updateSfxQuery(query: String) {
        _uiState.update { it.copy(sfxQuery = query) }
    }

    fun playSfxPreview(name: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(playingSfxName = name) }
            SoundCatalog.playPreview(name)
            if (_uiState.value.playingSfxName == name) {
                _uiState.update { it.copy(playingSfxName = null) }
            }
        }
    }

    // Audio & Captions
    fun importAudio(uri: Uri) {
        val name = queryDisplayName(uri) ?: "audio.mp3"
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { repo.importAudioTrack(uri, name) }
            res.fold(
                onSuccess = { info ->
                    _uiState.update { it.copy(audioTrack = info) }
                    showToast("Audio dimuat: ${info.name}", SnackbarType.SUCCESS)
                },
                onFailure = { showToast("Gagal memuat audio: ${it.message}", SnackbarType.ERROR) }
            )
        }
    }

    fun clearAudio() {
        _uiState.value.audioTrack?.filePath?.let { runCatching { File(it).delete() } }
        _uiState.update { it.copy(audioTrack = null) }
        showToast("Audio dihapus", SnackbarType.INFO)
    }

    fun importSrt(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                showToast("Gagal membaca file .srt", SnackbarType.ERROR)
                return@launch
            }
            val parsed = CodeParser.parseSrt(text)
            if (parsed.isEmpty()) {
                showToast("Tidak ada kapsyen terbaca. Pastikan format .srt valid.", SnackbarType.ERROR)
                return@launch
            }
            repo.saveCaptions(parsed)
            _uiState.update { it.copy(captions = parsed) }
            pushToWebView()
            showToast("Kapsyen dimuat: ${parsed.size} segmen", SnackbarType.SUCCESS)
        }
    }

    fun clearCaptions() {
        repo.saveCaptions(emptyList())
        _uiState.update { it.copy(captions = emptyList()) }
        pushToWebView()
        showToast("Kapsyen dihapus", SnackbarType.WARN)
    }

    // Media images for image props
    fun importImageForProp(propKey: String, uri: Uri) {
        val name = queryDisplayName(uri) ?: "image.png"
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { repo.importMediaImage(uri, name) }
            res.fold(
                onSuccess = { (img, dataUrl) ->
                    updatePropValue(propKey, PropValue.ImageVal(img.id, img.name, dataUrl))
                    _uiState.update { it.copy(mediaImages = repo.listMediaImages()) }
                    showToast("Gambar siap dipakai", SnackbarType.SUCCESS)
                },
                onFailure = { showToast("Gagal mengunggah gambar: ${it.message}", SnackbarType.ERROR) }
            )
        }
    }

    fun deleteMediaImage(id: String) {
        repo.deleteMediaImage(id)
        _uiState.update { it.copy(mediaImages = repo.listMediaImages()) }
        showToast("Gambar dihapus", SnackbarType.WARN)
    }

    fun clearAllMediaImages() {
        val (count, _) = repo.clearAllMediaImages()
        _uiState.update { it.copy(mediaImages = emptyList()) }
        showToast(if (count > 0) "$count gambar dihapus" else "Tidak ada gambar", SnackbarType.INFO)
    }

    // Gallery
    fun refreshGallery() {
        _uiState.update { it.copy(galleryVideos = repo.listGalleryVideos()) }
    }

    fun togglePlayGalleryVideo(filePath: String) {
        _uiState.update {
            it.copy(activeGalleryVideoPath = if (it.activeGalleryVideoPath == filePath) null else filePath)
        }
    }

    fun saveVideoToMovies(video: GalleryVideo) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { repo.saveVideoToDeviceMovies(video) }
            res.fold(
                onSuccess = { showToast("Disimpan ke Movies/CodeVideo", SnackbarType.SUCCESS) },
                onFailure = { showToast("Gagal menyimpan: ${it.message}", SnackbarType.ERROR) }
            )
        }
    }

    fun shareVideo(video: GalleryVideo) {
        val ctx = getApplication<Application>()
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", File(video.filePath))
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(Intent.createChooser(intent, "Bagikan video").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            showToast("Gagal membagikan video", SnackbarType.ERROR)
        }
    }

    fun deleteGalleryVideo(video: GalleryVideo) {
        if (_uiState.value.activeGalleryVideoPath == video.filePath) {
            _uiState.update { it.copy(activeGalleryVideoPath = null) }
        }
        repo.deleteVideo(video.fileName)
        refreshGallery()
        showToast("Video dihapus", SnackbarType.WARN)
    }

    // Saved compositions
    fun refreshSaved() {
        _uiState.update { it.copy(savedCompositions = repo.loadSaved()) }
    }

    fun saveComposition(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            showToast("Masukkan nama komposisi dulu", SnackbarType.WARN)
            return
        }
        val item = SavedComposition(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            code = _uiState.value.code,
            updatedAt = System.currentTimeMillis(),
            settings = _uiState.value.settings
        )
        val next = listOf(item) + _uiState.value.savedCompositions
        repo.saveSaved(next)
        _uiState.update { it.copy(savedCompositions = next) }
        showToast("Komposisi \"$trimmed\" disimpan", SnackbarType.SUCCESS)
    }

    fun loadComposition(item: SavedComposition) {
        updateCode(item.code, resetProps = false)
        _uiState.update { it.copy(settings = item.settings) }
        repo.saveSettings(item.settings)
        showTab(AppTab.EDITOR)
        showToast("Komposisi \"${item.name}\" dimuat", SnackbarType.SUCCESS)
    }

    fun deleteComposition(id: String) {
        val next = _uiState.value.savedCompositions.filterNot { it.id == id }
        repo.saveSaved(next)
        _uiState.update { it.copy(savedCompositions = next) }
        showToast("Komposisi dihapus", SnackbarType.WARN)
    }

    fun exportCompositionJson(): String {
        val payload = SavedComposition(
            id = "export",
            name = "CodeVideo Export",
            code = _uiState.value.code,
            updatedAt = System.currentTimeMillis(),
            settings = _uiState.value.settings
        )
        return json.encodeToString(payload)
    }

    fun importCompositionFromUri(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                showToast("File tidak dapat dibaca", SnackbarType.ERROR)
                return@launch
            }
            runCatching {
                val parsed = json.decodeFromString<SavedComposition>(text)
                updateCode(parsed.code, resetProps = true)
                _uiState.update { it.copy(settings = parsed.settings) }
                showToast("Komposisi berhasil diimpor", SnackbarType.SUCCESS)
            }.onFailure {
                // Fallback: treat as raw JS code
                updateCode(text, resetProps = true)
                showToast("Kode berhasil diimpor", SnackbarType.SUCCESS)
            }
        }
    }

    // Settings
    fun saveGroqKey(key: String) {
        val trimmed = key.trim()
        if (!Regex("^gsk_[A-Za-z0-9]{10,}$").matches(trimmed)) {
            showToast("Format key tidak valid (harus diawali gsk_)", SnackbarType.ERROR)
            return
        }
        repo.saveGroqKey(trimmed)
        _uiState.update { it.copy(groqKey = trimmed) }
        showToast("API key disimpan", SnackbarType.SUCCESS)
    }

    fun clearGroqKey() {
        repo.clearGroqKey()
        _uiState.update { it.copy(groqKey = "") }
        showToast("API key dihapus", SnackbarType.WARN)
    }

    fun refreshStorageAndMedia() {
        _uiState.update {
            it.copy(
                storageStats = repo.getStorageStats(),
                mediaImages = repo.listMediaImages()
            )
        }
    }

    fun runCleanup(kind: String) {
        if (_uiState.value.isRendering) {
            showToast("Tidak bisa membersihkan saat render berjalan", SnackbarType.WARN)
            return
        }
        val (files, bytes) = when (kind) {
            "tmp" -> {
                _uiState.update { it.copy(audioTrack = null) }
                repo.clearTmp()
            }
            "old_videos" -> repo.clearVideos(olderThanDays = 7)
            "jobs" -> {
                repo.clearJobs()
                _uiState.update { it.copy(renderJobs = emptyList()) }
                0 to 0L
            }
            "videos" -> repo.clearVideos(olderThanDays = null)
            "all" -> {
                _uiState.update { it.copy(audioTrack = null, renderJobs = emptyList()) }
                repo.clearAllData()
            }
            else -> 0 to 0L
        }
        refreshStorageAndMedia()
        refreshGallery()
        val msg = if (kind == "jobs") "Riwayat render dihapus"
        else if (files > 0) "$files file dihapus, ${formatBytes(bytes)} dibebaskan"
        else "Selesai. Tidak ada file yang perlu dihapus."
        showToast(msg, SnackbarType.SUCCESS)
    }

    // System info polling
    fun toggleSystemExpanded() {
        val next = !_uiState.value.systemExpanded
        _uiState.update { it.copy(systemExpanded = next) }
        if (next) {
            refreshSystem()
            startSysPolling()
        } else {
            stopSysPolling()
        }
    }

    private fun refreshSystem() {
        _uiState.update { it.copy(systemSnapshot = repo.getSystemSnapshot()) }
    }

    private fun startSysPolling() {
        sysPollJob?.cancel()
        sysPollJob = viewModelScope.launch {
            while (true) {
                refreshSystem()
                delay(3000)
            }
        }
    }

    private fun stopSysPolling() {
        sysPollJob?.cancel()
        sysPollJob = null
    }

    fun showToast(message: String, type: SnackbarType = SnackbarType.INFO) {
        snackbarJob?.cancel()
        val msg = SnackbarMessage(System.currentTimeMillis(), message, type)
        _uiState.update { it.copy(snackbar = msg) }
        snackbarJob = viewModelScope.launch {
            delay(if (type == SnackbarType.ERROR || type == SnackbarType.WARN) 4500L else 3000L)
            if (_uiState.value.snackbar?.id == msg.id) {
                _uiState.update { it.copy(snackbar = null) }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    override fun onCleared() {
        super.onCleared()
        stopSysPolling()
        cancelRenderFlag = true
    }

    companion object {
        fun formatBytes(b: Long): String = when {
            b >= 1_073_741_824L -> "%.2f GB".format(b / 1_073_741_824.0)
            b >= 1_048_576L -> "%.1f MB".format(b / 1_048_576.0)
            else -> "${(b / 1024L).coerceAtLeast(1)} KB"
        }

        fun formatUptime(sec: Long): String {
            val h = sec / 3600
            val m = (sec % 3600) / 60
            return if (h > 0) "$h jam $m mnt" else "$m mnt"
        }

        fun maskApiKey(key: String): String =
            if (key.length > 8) "${key.take(4)}••••${key.takeLast(4)}" else "••••"
    }
}
