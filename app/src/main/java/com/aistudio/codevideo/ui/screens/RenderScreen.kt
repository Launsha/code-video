package com.aistudio.codevideo.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.aistudio.codevideo.data.*
import com.aistudio.codevideo.engine.CompositionWebViewHtml
import com.aistudio.codevideo.engine.SoundCatalog
import com.aistudio.codevideo.ui.MainUiState
import com.aistudio.codevideo.ui.MainViewModel
import com.aistudio.codevideo.ui.components.*
import com.aistudio.codevideo.ui.theme.*
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RenderScreen(
    state: MainUiState,
    onAttachWebView: (WebView?) -> Unit,
    onWebViewReady: () -> Unit,
    onTogglePreview: () -> Unit,
    onStartRender: () -> Unit,
    onStopRender: () -> Unit,
    onToggleSystem: () -> Unit,
    onDismissJobs: () -> Unit,
    onRemoveJob: (String) -> Unit,
    onOpenGallery: () -> Unit,
    onUpdateSettings: ((RenderSettings) -> RenderSettings) -> Unit,
    onToggleFollowConfig: (Boolean) -> Unit,
    onPickAudio: (Uri) -> Unit,
    onClearAudio: () -> Unit,
    onImportSrt: (Uri) -> Unit,
    onClearCaptions: () -> Unit,
    onSfxQueryChange: (String) -> Unit,
    onPlaySfx: (String) -> Unit,
    onCopyToast: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onPickAudio)
    }
    val srtPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onImportSrt)
    }

    val (dimW, dimH) = state.settings.computeDimensions()
    val filteredSfx = remember(state.sfxQuery) {
        val q = state.sfxQuery.trim().lowercase()
        if (q.isEmpty()) SoundCatalog.effects.take(40)
        else SoundCatalog.effects.filter {
            it.name.lowercase().contains(q) || it.categoryLabel.lowercase().contains(q)
        }.take(60)
    }
    var customDurText by remember(state.settings.durationSec) {
        mutableStateOf(
            if (state.settings.durationSec % 1f == 0f) state.settings.durationSec.toInt().toString()
            else state.settings.durationSec.toString()
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
    ) {
        // 1. Render History card
        if (state.renderJobs.isNotEmpty()) {
            item {
                SectionCard {
                    CardHeader(
                        icon = Icons.Rounded.History,
                        title = "Riwayat render",
                        trailing = {
                            TextButton(onClick = onDismissJobs) {
                                Icon(Icons.Rounded.Close, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Tutup")
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.renderJobs.take(5).forEach { job ->
                            val statusColor = when (job.status) {
                                JobStatus.RUNNING -> MaterialTheme.colorScheme.primary
                                JobStatus.DONE -> StatusOk
                                JobStatus.ERROR -> StatusError
                            }
                            val statusLabel = when (job.status) {
                                JobStatus.RUNNING -> "Berjalan"
                                JobStatus.DONE -> "Selesai"
                                JobStatus.ERROR -> "Gagal"
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(job.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${job.width}×${job.height} · ${job.fps} fps · ${job.duration} dtk",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(statusLabel, style = MaterialTheme.typography.labelMedium, color = statusColor)
                                }
                                if (job.status == JobStatus.RUNNING && job.totalFrames > 0) {
                                    LinearProgressIndicator(
                                        progress = { job.frames.toFloat() / job.totalFrames.toFloat() },
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                                    )
                                }
                                if (job.status == JobStatus.ERROR && !job.error.isNullOrBlank()) {
                                    Text(job.error, style = MaterialTheme.typography.bodySmall, color = StatusError)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (job.status == JobStatus.DONE) {
                                        OutlinedButton(onClick = onOpenGallery) {
                                            Icon(Icons.Rounded.VideoLibrary, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Galeri")
                                        }
                                    }
                                    if (job.status != JobStatus.RUNNING) {
                                        TextButton(onClick = { onRemoveJob(job.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Hapus")
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }

        // 2. System Info dropdown
        item {
            SectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleSystem() }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Memory, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text("Info sistem", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(StatusOk))
                            Text("live", style = MaterialTheme.typography.labelSmall, color = StatusOk)
                        }
                        Icon(
                            if (state.systemExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                AnimatedVisibility(visible = state.systemExpanded) {
                    state.systemSnapshot?.let { sys ->
                        val ramPct = if (sys.ramTotalBytes > 0) sys.ramUsedBytes.toFloat() / sys.ramTotalBytes else 0f
                        val diskPct = if (sys.diskTotalBytes > 0) (1f - sys.diskFreeBytes.toFloat() / sys.diskTotalBytes) else 0f
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatTile(
                                label = "RAM dipakai",
                                value = "${MainViewModel.formatBytes(sys.ramUsedBytes)} / ${MainViewModel.formatBytes(sys.ramTotalBytes)}",
                                progress = ramPct,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile(
                                    label = "RAM tersedia",
                                    value = MainViewModel.formatBytes(sys.ramAvailBytes),
                                    modifier = Modifier.weight(1f)
                                )
                                StatTile(
                                    label = "App memory",
                                    value = MainViewModel.formatBytes(sys.appUsedBytes),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile(
                                    label = "Disk bebas",
                                    value = MainViewModel.formatBytes(sys.diskFreeBytes),
                                    progress = diskPct,
                                    modifier = Modifier.weight(1f)
                                )
                                StatTile(
                                    label = "Uptime",
                                    value = MainViewModel.formatUptime(sys.uptimeSec),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Preview & Render card (real JS Canvas 2D WebView!)
        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.Visibility, title = "Preview")
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(StageBlack)
                ) {
                    CanvasWebViewHost(
                        modifier = Modifier.fillMaxSize(),
                        onCreated = onAttachWebView,
                        onReady = onWebViewReady
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onTogglePreview,
                        enabled = !state.isRendering,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("preview_button")
                    ) {
                        Icon(
                            if (state.isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isPreviewPlaying) "Jeda" else "Preview")
                    }
                    if (!state.isRendering) {
                        Button(
                            onClick = onStartRender,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("render_button")
                        ) {
                            Icon(Icons.Rounded.MovieCreation, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Render")
                        }
                    } else {
                        Button(
                            onClick = onStopRender,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StatusErrorContainer,
                                contentColor = StatusError
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("stop_render_button")
                        ) {
                            Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Stop")
                        }
                    }
                }

                if (state.isRendering) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(StatusWarn.copy(alpha = 0.12f))
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Rounded.PanTool, null, tint = StatusWarn, modifier = Modifier.size(18.dp))
                        Text(
                            "Jangan tutup atau tinggalkan aplikasi ini saat render berlangsung. Layar sebaiknya tetap menyala.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarn
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { state.renderProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(state.renderProgressText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${(state.renderProgress * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // 4. Audio card
        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.MusicNote, title = "Audio", subtitleTag = "(opsional)")
                Spacer(modifier = Modifier.height(12.dp))
                val track = state.audioTrack
                if (track == null) {
                    OutlinedButton(onClick = { audioPicker.launch(arrayOf("audio/*")) }) {
                        Icon(Icons.Rounded.AudioFile, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Pilih audio")
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Format mp3, wav, m4a, ogg. Maks 60 MB.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.Album, null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${MainViewModel.formatBytes(track.sizeBytes)} · ${"%.1f".format(track.durationSec)} dtk",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onClearAudio) {
                            Icon(Icons.Rounded.Close, "Hapus audio", tint = StatusError)
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Loop audio", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Ulangi otomatis jika lebih pendek dari video",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.settings.loopAudio,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(loopAudio = checked) } }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                VolumeRow("Volume audio utama", state.settings.mainVolume) { v ->
                    onUpdateSettings { it.copy(mainVolume = v) }
                }
                VolumeRow("Volume efek suara", state.settings.sfxVolume) { v ->
                    onUpdateSettings { it.copy(sfxVolume = v) }
                }
            }
        }

        // 5. Captions card
        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.ClosedCaption, title = "Kapsyen untuk composition")
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    if (state.captions.isEmpty()) "Belum ada kapsyen. Impor file .srt untuk tersedia sebagai C dan captions di kode."
                    else "${state.captions.size} segmen, ${state.captions.sumOf { it.words.size }} kata, sampai ${"%.1f".format(state.captions.last().end)} detik.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { srtPicker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Impor .srt")
                    }
                    OutlinedButton(onClick = onClearCaptions, enabled = state.captions.isNotEmpty()) {
                        Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Hapus")
                    }
                }
            }
        }

        // 6. Render Settings card
        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.Settings, title = "Pengaturan Render")
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Config dari kode", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (state.configError != null) state.configError
                            else if (state.codeConfig != null) "Blok /* config {...} */ aktif"
                            else "Tidak ada blok config di kode",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.configError != null) StatusError else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.followCodeConfig,
                        onCheckedChange = onToggleFollowConfig
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text("Resolusi (sisi terpanjang)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(480, 720, 1080, 1440, 2160).forEach { sz ->
                        SelectableChip(
                            label = "${sz}p",
                            selected = state.settings.size == sz,
                            onClick = { onUpdateSettings { it.copy(size = sz) } }
                        )
                    }
                }
                if (state.settings.size >= 1440) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        if (state.settings.size >= 2160) "Render 4K butuh waktu lama dan memori besar."
                        else "Render 1440p ke atas lebih lama dan butuh memori lebih besar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusWarn
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("Rasio aspek", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AspectRatioOption.entries.forEach { opt ->
                        SelectableChip(
                            label = opt.value,
                            selected = state.settings.ratio == opt.value,
                            onClick = { onUpdateSettings { it.copy(ratio = opt.value) } }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("Kualitas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QualityOption.entries.forEach { q ->
                        SelectableChip(
                            label = q.label,
                            selected = state.settings.quality == q.value,
                            onClick = { onUpdateSettings { it.copy(quality = q.value) } }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("FPS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(24, 30, 60).forEach { fps ->
                        SelectableChip(
                            label = "$fps",
                            selected = state.settings.fps == fps,
                            onClick = { onUpdateSettings { it.copy(fps = fps) } }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("Durasi", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3f, 5f, 10f).forEach { d ->
                        SelectableChip(
                            label = "${d.toInt()} detik",
                            selected = !state.settings.customDuration && state.settings.durationSec == d,
                            onClick = { onUpdateSettings { it.copy(durationSec = d, customDuration = false) } }
                        )
                    }
                    SelectableChip(
                        label = "Kustom",
                        selected = state.settings.customDuration,
                        onClick = { onUpdateSettings { it.copy(customDuration = true) } }
                    )
                }
                if (state.settings.customDuration) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = customDurText,
                            onValueChange = { s ->
                                customDurText = s
                                s.toFloatOrNull()?.takeIf { it > 0f }?.let { d ->
                                    onUpdateSettings { it.copy(durationSec = d) }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.width(120.dp)
                        )
                        Text("detik", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (state.settings.durationSec > 120f) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Durasi di atas 120 detik memakan waktu dan memori lebih besar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusWarn
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("${dimW}×${dimH}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("${state.settings.totalFrames} frame", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(QualityOption.fromValue(state.settings.quality).label, style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        // 7. Sound Effects Catalog (532 effects!)
        item {
            SectionCard {
                CardHeader(
                    icon = Icons.Rounded.GraphicEq,
                    title = "Efek suara",
                    subtitleTag = "(${SoundCatalog.totalCount} tersedia)"
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    if (state.timelineError != null) state.timelineError
                    else if (state.timelineEvents.isEmpty()) "Tambahkan blok /* timeline [...] */ di kode. Ketuk play untuk pratinjau."
                    else "${state.timelineEvents.size} event timeline ditemukan di kode.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.timelineError != null) StatusError else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.sfxQuery,
                    onValueChange = onSfxQueryChange,
                    placeholder = { Text("Cari efek (whoosh, klik, ding, impact...)") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("sfx_search_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    filteredSfx.take(12).forEachIndexed { idx, sfx ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sfx.name, style = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface))
                                Text(
                                    "${sfx.categoryLabel} · ${"%.2f".format(sfx.durationSec)} dtk",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString("""{"t":0.0,"n":"${sfx.name}","v":0.8}"""))
                                    onCopyToast("Disalin: ${sfx.name}")
                                }
                            ) {
                                Icon(Icons.Rounded.ContentCopy, "Salin JSON", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onPlaySfx(sfx.name) }) {
                                Icon(
                                    if (state.playingSfxName == sfx.name) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                                    "Putar ${sfx.name}",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (idx < filteredSfx.take(12).lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VolumeRow(label: String, value: Float, onValueChange: (Float) -> Unit) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${(value * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..2f
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CanvasWebViewHost(
    modifier: Modifier = Modifier,
    onCreated: (WebView?) -> Unit,
    onReady: () -> Unit
) {
    val html = remember { CompositionWebViewHtml.buildHtml() }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                setBackgroundColor(android.graphics.Color.BLACK)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        onReady()
                    }
                }
                loadDataWithBaseURL("https://codevideo.local/", html, "text/html", "utf-8", null)
                onCreated(this)
            }
        }
    )
}
