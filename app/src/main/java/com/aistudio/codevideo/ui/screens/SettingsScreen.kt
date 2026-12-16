package com.aistudio.codevideo.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.aistudio.codevideo.ui.MainUiState
import com.aistudio.codevideo.ui.MainViewModel
import com.aistudio.codevideo.ui.components.CardHeader
import com.aistudio.codevideo.ui.components.EmptyStateCard
import com.aistudio.codevideo.ui.components.SectionCard
import com.aistudio.codevideo.ui.components.StatTile
import com.aistudio.codevideo.ui.theme.StatusError
import com.aistudio.codevideo.ui.theme.StatusErrorContainer
import com.aistudio.codevideo.ui.theme.StatusOk

@Composable
fun SettingsScreen(
    state: MainUiState,
    onSaveGroqKey: (String) -> Unit,
    onClearGroqKey: () -> Unit,
    onRefreshStorage: () -> Unit,
    onCleanup: (String) -> Unit,
    onDeleteMediaImage: (String) -> Unit,
    onClearMediaImages: () -> Unit
) {
    var keyInput by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var confirmCleanup by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
    ) {
        // Groq API key
        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.Key, title = "API key Groq")
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        placeholder = { Text("gsk_...") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "Tampilkan key"
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        onSaveGroqKey(keyInput)
                        keyInput = ""
                    }) {
                        Icon(Icons.Rounded.Save, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Simpan")
                    }
                    TextButton(
                        onClick = {
                            confirmCleanup = Triple("clear_key", "Hapus API key?", "Key Groq akan dihapus dari perangkat ini.")
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = StatusError),
                        enabled = state.groqKey.isNotEmpty()
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Hapus key")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val hasKey = state.groqKey.isNotEmpty()
                    Icon(
                        if (hasKey) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                        null,
                        tint = if (hasKey) StatusOk else StatusError,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        if (hasKey) "Tersimpan: ${MainViewModel.maskApiKey(state.groqKey)}"
                        else "Belum ada key",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasKey) StatusOk else StatusError
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Key disimpan di penyimpanan lokal perangkat ini. Buat key di console.groq.com.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Storage usage & cleanup
        item {
            SectionCard {
                CardHeader(
                    icon = Icons.Rounded.Storage,
                    title = "Penyimpanan",
                    trailing = {
                        TextButton(onClick = onRefreshStorage) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Muat ulang")
                        }
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                state.storageStats?.let { st ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("Video", "${st.videoCount} file", MainViewModel.formatBytes(st.videoBytes), modifier = Modifier.weight(1f))
                            StatTile("Thumbnail", "${st.thumbCount} file", MainViewModel.formatBytes(st.thumbBytes), modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("File sementara", "${st.tmpCount} file", MainViewModel.formatBytes(st.tmpBytes), modifier = Modifier.weight(1f))
                            StatTile("Riwayat render", "${st.jobCount} item", modifier = Modifier.weight(1f))
                        }
                        StatTile(
                            "Disk bebas",
                            "${MainViewModel.formatBytes(st.diskFreeBytes)} dari ${MainViewModel.formatBytes(st.diskTotalBytes)}",
                            progress = if (st.diskTotalBytes > 0) 1f - (st.diskFreeBytes.toFloat() / st.diskTotalBytes) else 0f,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "Komposisi tersimpan, draf kode, dan API key tidak ikut terhapus.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { confirmCleanup = Triple("tmp", "Bersihkan file sementara?", "Audio yang sudah dimuat akan dihapus.") },
                            modifier = Modifier.weight(1f)
                        ) { Text("File sementara") }
                        OutlinedButton(
                            onClick = { confirmCleanup = Triple("old_videos", "Hapus video > 7 hari?", "Semua video lebih dari 7 hari akan dihapus.") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Video > 7 hari") }
                    }
                    OutlinedButton(
                        onClick = { confirmCleanup = Triple("jobs", "Hapus riwayat render?", "Video di Galeri tetap aman.") },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Hapus riwayat render") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { confirmCleanup = Triple("videos", "Hapus semua video?", "Semua video di Galeri akan dihapus permanen.") },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusErrorContainer, contentColor = StatusError),
                            modifier = Modifier.weight(1f)
                        ) { Text("Hapus video") }
                        Button(
                            onClick = { confirmCleanup = Triple("all", "Hapus semua data?", "Video, thumbnail, file sementara, dan riwayat akan dihapus.") },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusErrorContainer, contentColor = StatusError),
                            modifier = Modifier.weight(1f)
                        ) { Text("Hapus semua") }
                    }
                }
            }
        }

        // Uploaded images library
        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.Image, title = "Gambar unggahan")
                Spacer(modifier = Modifier.height(8.dp))
                if (state.mediaImages.isEmpty()) {
                    EmptyStateCard(icon = Icons.Rounded.Image, message = "Belum ada gambar unggahan.")
                } else {
                    state.mediaImages.forEach { img ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(img.name, style = MaterialTheme.typography.bodyMedium)
                                Text(MainViewModel.formatBytes(img.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onDeleteMediaImage(img.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, "Hapus", tint = StatusError)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onClearMediaImages,
                        colors = ButtonDefaults.buttonColors(containerColor = StatusErrorContainer, contentColor = StatusError)
                    ) { Text("Hapus semua gambar") }
                }
            }
        }

        // Transcription model info
        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.Info, title = "Model transkripsi")
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Model: whisper-large-v3-turbo lewat Groq. Batas file paket gratis adalah 25 MB.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    confirmCleanup?.let { (action, title, msg) ->
        AlertDialog(
            onDismissRequest = { confirmCleanup = null },
            title = { Text(title) },
            text = { Text(msg) },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (action == "clear_key") onClearGroqKey() else onCleanup(action)
                        confirmCleanup = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = StatusError)
                ) { Text("Ya, hapus") }
            },
            dismissButton = {
                TextButton(onClick = { confirmCleanup = null }) { Text("Batal") }
            }
        )
    }
}
