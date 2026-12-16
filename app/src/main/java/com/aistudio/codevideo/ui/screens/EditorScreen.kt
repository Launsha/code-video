package com.aistudio.codevideo.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.codevideo.data.*
import com.aistudio.codevideo.ui.MainUiState
import com.aistudio.codevideo.ui.components.CardHeader
import com.aistudio.codevideo.ui.components.EmptyStateCard
import com.aistudio.codevideo.ui.components.SectionCard
import com.aistudio.codevideo.ui.theme.*
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    state: MainUiState,
    onSelectTemplate: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onResetCode: () -> Unit,
    onExportJson: () -> Unit,
    onImportUri: (android.net.Uri) -> Unit,
    onRunLint: () -> Unit,
    onPropChange: (String, PropValue) -> Unit,
    onResetProps: () -> Unit,
    onPickImageForProp: (String, android.net.Uri) -> Unit
) {
    var tplMenuExpanded by remember { mutableStateOf(false) }
    val selectedTpl = remember(state.selectedTemplateKey) {
        Templates.all.find { it.key == state.selectedTemplateKey } ?: Templates.defaultTemplate
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onImportUri) }

    var pendingImagePropKey by remember { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val key = pendingImagePropKey
        if (uri != null && key != null) {
            onPickImageForProp(key, uri)
        }
        pendingImagePropKey = null
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
    ) {
        // Template card
        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.Category, title = "Template")
                Spacer(modifier = Modifier.height(12.dp))
                ExposedDropdownMenuBox(
                    expanded = tplMenuExpanded,
                    onExpandedChange = { tplMenuExpanded = it }
                ) {
                    OutlinedTextField(
                        value = "${selectedTpl.label} (${selectedTpl.category})",
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = tplMenuExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("template_dropdown"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )
                    ExposedDropdownMenu(
                        expanded = tplMenuExpanded,
                        onDismissRequest = { tplMenuExpanded = false }
                    ) {
                        Templates.all.forEach { tpl ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(tpl.label)
                                        Text(
                                            tpl.category,
                                            color = MaterialTheme.colorScheme.primary,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                },
                                onClick = {
                                    tplMenuExpanded = false
                                    onSelectTemplate(tpl.key)
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Pilih template untuk mengisi kode. Kode bisa diedit setelahnya.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Composition code editor
        item {
            SectionCard {
                CardHeader(icon = Icons.Rounded.Code, title = "Composition")
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.code,
                    onValueChange = onCodeChange,
                    textStyle = CodeTextStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 260.dp, max = 420.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .testTag("code_editor_input"),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onResetCode,
                        modifier = Modifier.testTag("reset_code_button"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset")
                    }
                    OutlinedButton(
                        onClick = onExportJson,
                        modifier = Modifier.testTag("export_code_button"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ekspor")
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/*")) },
                        modifier = Modifier.testTag("import_code_button"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Impor")
                    }
                }
            }
        }

        // Code Lint card
        item {
            SectionCard {
                CardHeader(
                    icon = Icons.Rounded.Spellcheck,
                    title = "Cek kode",
                    trailing = {
                        TextButton(
                            onClick = onRunLint,
                            modifier = Modifier.testTag("lint_run_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Periksa")
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (!state.lintRan) {
                    Text(
                        text = "Memeriksa aturan composition (tanpa Math.random, Date, fetch, dll), blok props, config, timeline, dan keseimbangan save/restore. Pemeriksaan otomatis berjalan sebelum render.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (state.lintIssues.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StatusOk.copy(alpha = 0.12f))
                            .padding(12.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = StatusOk, modifier = Modifier.size(18.dp))
                        Text(
                            "Semua pemeriksaan lulus! Siap dirender.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusOk
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.lintIssues.forEach { issue ->
                            val color = when (issue.level) {
                                LintLevel.ERROR -> StatusError
                                LintLevel.WARN -> StatusWarn
                                LintLevel.INFO -> StatusInfo
                            }
                            val icon = when (issue.level) {
                                LintLevel.ERROR -> Icons.Rounded.Error
                                LintLevel.WARN -> Icons.Rounded.Warning
                                LintLevel.INFO -> Icons.Rounded.Info
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(color.copy(alpha = 0.1f))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(icon, null, tint = color, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    val prefix = issue.line?.let { "Baris $it · " } ?: ""
                                    Text(
                                        text = "$prefix${issue.message}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dynamic Props panel
        item {
            SectionCard {
                CardHeader(
                    icon = Icons.Rounded.Tune,
                    title = "Props",
                    trailing = {
                        TextButton(
                            onClick = onResetProps,
                            enabled = state.propDefs.isNotEmpty(),
                            modifier = Modifier.testTag("reset_props_button")
                        ) {
                            Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Default")
                        }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (state.propDefs.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Tune,
                        message = "Template ini tidak memiliki props. Tambahkan /* props [...] */ di baris pertama untuk membuat kontrol otomatis."
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.propDefs.forEachIndexed { idx, def ->
                            val value = state.propValues[def.key]
                            PropRow(
                                def = def,
                                value = value,
                                onChange = { onPropChange(def.key, it) },
                                onPickImage = {
                                    pendingImagePropKey = def.key
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            )
                            if (idx < state.propDefs.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PropRow(
    def: PropDef,
    value: PropValue?,
    onChange: (PropValue) -> Unit,
    onPickImage: () -> Unit
) {
    var showColorDialog by remember { mutableStateOf(false) }

    when (def.type) {
        "range" -> {
            val min = (def.min ?: 0.0).toFloat()
            val max = (def.max ?: 10.0).toFloat()
            val current = ((value as? PropValue.NumberVal)?.value ?: def.defaultNumber).toFloat().coerceIn(min, max)
            val display = if (def.step != null && def.step >= 1.0) current.roundToInt().toString() else "%.2f".format(current)
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(def.label, style = MaterialTheme.typography.bodyMedium)
                    Text(display, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = current,
                    onValueChange = { onChange(PropValue.NumberVal(it.toDouble())) },
                    valueRange = min..max
                )
            }
        }
        "checkbox" -> {
            val checked = (value as? PropValue.BoolVal)?.value ?: def.defaultBoolean
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(def.label, style = MaterialTheme.typography.bodyMedium)
                Checkbox(
                    checked = checked,
                    onCheckedChange = { onChange(PropValue.BoolVal(it)) }
                )
            }
        }
        "color" -> {
            val hex = (value as? PropValue.ColorVal)?.hex ?: def.defaultString.ifBlank { "#d0bcff" }
            val parsedColor = remember(hex) {
                runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Primary)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(def.label, style = MaterialTheme.typography.bodyMedium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showColorDialog = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(hex.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(parsedColor)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                    )
                }
            }
            if (showColorDialog) {
                ColorPickerDialog(
                    initialHex = hex,
                    onDismiss = { showColorDialog = false },
                    onSelect = {
                        onChange(PropValue.ColorVal(it))
                        showColorDialog = false
                    }
                )
            }
        }
        "number" -> {
            val textVal = ((value as? PropValue.NumberVal)?.value ?: def.defaultNumber).toString()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(def.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                OutlinedTextField(
                    value = textVal,
                    onValueChange = { s -> s.toDoubleOrNull()?.let { onChange(PropValue.NumberVal(it)) } },
                    singleLine = true,
                    modifier = Modifier.width(140.dp)
                )
            }
        }
        "image" -> {
            val imgVal = value as? PropValue.ImageVal
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(def.label, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        imgVal?.name?.ifBlank { "Belum ada gambar" } ?: "Belum ada gambar",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = onPickImage) {
                        Text("Unggah")
                    }
                    if (!imgVal?.id.isNullOrBlank()) {
                        IconButton(onClick = { onChange(PropValue.ImageVal("")) }) {
                            Icon(Icons.Rounded.Close, "Hapus gambar", tint = StatusError)
                        }
                    }
                }
            }
        }
        else -> {
            val text = (value as? PropValue.TextVal)?.value ?: def.defaultString
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Text(def.label, style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { onChange(PropValue.TextVal(it)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ColorPickerDialog(
    initialHex: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val swatches = listOf(
        "#d0bcff", "#a8dbb0", "#60a5fa", "#4ade80", "#f472b6", "#fbbf24",
        "#f87171", "#38bdf8", "#a78bfa", "#34d399", "#ffffff", "#141218"
    )
    var hexInput by remember { mutableStateOf(initialHex) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih warna") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    swatches.take(6).forEach { hex ->
                        ColorSwatchCircle(hex, hex.equals(hexInput, true)) { hexInput = hex }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    swatches.drop(6).forEach { hex ->
                        ColorSwatchCircle(hex, hex.equals(hexInput, true)) { hexInput = hex }
                    }
                }
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { hexInput = it },
                    label = { Text("Hex (#rrggbb)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val valid = if (Regex("^#[0-9a-fA-F]{6}$").matches(hexInput.trim())) hexInput.trim() else initialHex
                onSelect(valid)
            }) { Text("Terapkan") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
private fun ColorSwatchCircle(hex: String, selected: Boolean, onClick: () -> Unit) {
    val color = remember(hex) { Color(android.graphics.Color.parseColor(hex)) }
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(34.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}
