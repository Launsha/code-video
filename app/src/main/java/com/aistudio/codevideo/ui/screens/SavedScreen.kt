package com.aistudio.codevideo.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aistudio.codevideo.data.SavedComposition
import com.aistudio.codevideo.ui.MainUiState
import com.aistudio.codevideo.ui.components.CardHeader
import com.aistudio.codevideo.ui.components.EmptyStateCard
import com.aistudio.codevideo.ui.components.SectionCard
import com.aistudio.codevideo.ui.theme.StatusError
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SavedScreen(
    state: MainUiState,
    onSave: (String) -> Unit,
    onLoad: (SavedComposition) -> Unit,
    onDelete: (String) -> Unit
) {
    var saveName by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<SavedComposition?>(null) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
    ) {
        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.Save, title = "Simpan komposisi")
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = saveName,
                        onValueChange = { if (it.length <= 60) saveName = it },
                        placeholder = { Text("Nama komposisi") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_name_input")
                    )
                    Button(
                        onClick = {
                            onSave(saveName)
                            if (saveName.isNotBlank()) saveName = ""
                        },
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("save_composition_button")
                    ) {
                        Icon(Icons.Rounded.Save, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Simpan")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Tersimpan di perangkat ini. Gunakan Ekspor di tab Editor untuk memindahkannya.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.List, title = "Daftar tersimpan")
                Spacer(modifier = Modifier.height(8.dp))
                if (state.savedCompositions.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.BookmarkBorder,
                        message = "Belum ada komposisi tersimpan."
                    )
                }
            }
        }

        if (state.savedCompositions.isNotEmpty()) {
            item {
                SectionCard {
                    state.savedCompositions.forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${item.settings.ratio} · ${item.settings.size}p · ${item.settings.fps} fps · ${dateFmt.format(Date(item.updatedAt))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onLoad(item) }) {
                                Icon(Icons.Rounded.OpenInNew, "Muat", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { pendingDelete = item }) {
                                Icon(Icons.Rounded.DeleteOutline, "Hapus", tint = StatusError)
                            }
                        }
                        if (idx < state.savedCompositions.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Hapus komposisi?") },
            text = { Text("Komposisi \"${target.name}\" akan dihapus permanen.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(target.id)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = StatusError)
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Batal") }
            }
        )
    }
}
