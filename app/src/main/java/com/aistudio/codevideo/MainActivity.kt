package com.aistudio.codevideo

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aistudio.codevideo.data.AppTab
import com.aistudio.codevideo.data.SnackbarType
import com.aistudio.codevideo.ui.MainViewModel
import com.aistudio.codevideo.ui.components.ToastOverlay
import com.aistudio.codevideo.ui.screens.*
import com.aistudio.codevideo.ui.theme.CodeVideoTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            CodeVideoTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                // Keep screen awake while rendering
                DisposableEffect(state.isRendering) {
                    if (state.isRendering) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    onDispose {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        topBar = {
                            TopAppBar(
                                title = {
                                    Text(
                                        text = state.activeTab.title,
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.background,
                                    titleContentColor = MaterialTheme.colorScheme.onBackground
                                )
                            )
                        },
                        bottomBar = {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                tonalElevation = 0.dp
                            ) {
                                AppTab.entries.forEach { tab ->
                                    val selected = state.activeTab == tab
                                    val icon = when (tab) {
                                        AppTab.EDITOR -> if (selected) Icons.Rounded.Code else Icons.Outlined.Code
                                        AppTab.RENDER -> if (selected) Icons.Rounded.MovieCreation else Icons.Outlined.MovieCreation
                                        AppTab.GALLERY -> if (selected) Icons.Rounded.VideoLibrary else Icons.Outlined.VideoLibrary
                                        AppTab.SAVED -> if (selected) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder
                                        AppTab.DOCS -> if (selected) Icons.Rounded.MenuBook else Icons.Outlined.MenuBook
                                        AppTab.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
                                    }
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.showTab(tab) },
                                        icon = { Icon(icon, contentDescription = tab.label) },
                                        label = { Text(tab.label, maxLines = 1) },
                                        alwaysShowLabel = true,
                                        modifier = Modifier.testTag("nav_${tab.route}")
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            Crossfade(targetState = state.activeTab, label = "tab_fade") { tab ->
                                when (tab) {
                                    AppTab.EDITOR -> EditorScreen(
                                        state = state,
                                        onSelectTemplate = viewModel::selectTemplate,
                                        onCodeChange = { viewModel.updateCode(it) },
                                        onResetCode = viewModel::resetToDefaultTemplate,
                                        onExportJson = { shareTextFile("composition.json", "application/json", viewModel.exportCompositionJson()) },
                                        onImportUri = viewModel::importCompositionFromUri,
                                        onRunLint = { viewModel.runLint() },
                                        onPropChange = viewModel::updatePropValue,
                                        onResetProps = viewModel::resetPropsToDefault,
                                        onPickImageForProp = viewModel::importImageForProp
                                    )
                                    AppTab.RENDER -> RenderScreen(
                                        state = state,
                                        onAttachWebView = viewModel::attachWebView,
                                        onWebViewReady = viewModel::pushToWebView,
                                        onTogglePreview = viewModel::togglePreview,
                                        onStartRender = viewModel::startRender,
                                        onStopRender = viewModel::stopRender,
                                        onToggleSystem = viewModel::toggleSystemExpanded,
                                        onDismissJobs = viewModel::dismissCompletedJobs,
                                        onRemoveJob = viewModel::removeJob,
                                        onOpenGallery = { viewModel.showTab(AppTab.GALLERY) },
                                        onUpdateSettings = viewModel::updateSettings,
                                        onToggleFollowConfig = viewModel::toggleFollowCodeConfig,
                                        onPickAudio = viewModel::importAudio,
                                        onClearAudio = viewModel::clearAudio,
                                        onImportSrt = viewModel::importSrt,
                                        onClearCaptions = viewModel::clearCaptions,
                                        onSfxQueryChange = viewModel::updateSfxQuery,
                                        onPlaySfx = viewModel::playSfxPreview,
                                        onCopyToast = { msg -> viewModel.showToast(msg, SnackbarType.SUCCESS) }
                                    )
                                    AppTab.GALLERY -> GalleryScreen(
                                        state = state,
                                        onRefresh = viewModel::refreshGallery,
                                        onTogglePlay = viewModel::togglePlayGalleryVideo,
                                        onSaveToMovies = viewModel::saveVideoToMovies,
                                        onShare = viewModel::shareVideo,
                                        onDelete = viewModel::deleteGalleryVideo
                                    )
                                    AppTab.SAVED -> SavedScreen(
                                        state = state,
                                        onSave = viewModel::saveComposition,
                                        onLoad = viewModel::loadComposition,
                                        onDelete = viewModel::deleteComposition
                                    )
                                    AppTab.DOCS -> DocsScreen(
                                        state = state,
                                        onShareDocs = { shareTextFile("code-video-dokumentasi.md", "text/markdown", state.docsMarkdown) },
                                        onCopiedToast = { viewModel.showToast("Dokumentasi disalin", SnackbarType.SUCCESS) }
                                    )
                                    AppTab.SETTINGS -> SettingsScreen(
                                        state = state,
                                        onSaveGroqKey = viewModel::saveGroqKey,
                                        onClearGroqKey = viewModel::clearGroqKey,
                                        onRefreshStorage = viewModel::refreshStorageAndMedia,
                                        onCleanup = viewModel::runCleanup,
                                        onDeleteMediaImage = viewModel::deleteMediaImage,
                                        onClearMediaImages = viewModel::clearAllMediaImages
                                    )
                                }
                            }
                        }
                    }

                    ToastOverlay(
                        snackbar = state.snackbar,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 90.dp)
                    )
                }
            }
        }
    }

    private fun shareTextFile(fileName: String, mimeType: String, content: String) {
        runCatching {
            val dir = File(filesDir, "exports").apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeText(content)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Bagikan $fileName"))
        }.onFailure {
            viewModel.showToast("Gagal membagikan file", SnackbarType.ERROR)
        }
    }
}
