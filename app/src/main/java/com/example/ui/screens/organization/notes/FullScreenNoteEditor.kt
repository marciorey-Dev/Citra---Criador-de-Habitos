package com.example.ui.screens.organization.notes

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import com.example.ui.theme.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.PreferencesManager
import com.example.data.model.Category
import com.example.data.model.Habit
import com.example.data.model.Note
import com.example.data.model.NoteVersion
import com.example.data.model.Task
import com.example.ui.screens.organization.QuickAddTaskDialog
import com.example.ui.FlexiblePomodoroState
import com.example.ui.theme.GreenAccent
import com.example.ui.theme.RedAction
import com.example.util.CitraDocsFileManager
import com.example.util.FastBlur
import com.example.util.MediaStorageHelper
import com.example.util.InlineMarkdownHelper
import com.example.util.NoteAudioPlaybackManager
import com.example.util.NoteExportHelper
import com.example.util.NotePaginationType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt

enum class NoteEditorMode(val label: String) {
    LIVE_PREVIEW("Edição"),
    READING("Leitura")
}

object NoteEditorSaveBridge {
    var onSaveOpenNote: (() -> Unit)? = null
    fun requestSave() {
        onSaveOpenNote?.invoke()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullScreenNoteEditor(
    initialNote: Note?,
    categories: List<Category>,
    allNotes: List<Note> = emptyList(),
    tasks: List<Task> = emptyList(),
    habits: List<Habit> = emptyList(),
    pomodoroState: FlexiblePomodoroState? = null,
    onNavigateToTimer: (() -> Unit)? = null,
    onSaveAndClose: (title: String, content: String, category: String, isPinned: Boolean, bgUri: String?, blur: Float, brightness: Float, noteColor: String?) -> Unit,
    onSaveOnly: ((title: String, content: String, category: String, isPinned: Boolean, bgUri: String?, blur: Float, brightness: Float, noteColor: String?) -> Unit)? = null,
    onClose: () -> Unit = {},
    onDelete: (() -> Unit)? = null,
    onOpenLinkedNote: ((Note) -> Unit)? = null,
    onConvertChecklistToTask: ((title: String, date: String) -> Unit)? = null,
    initialMode: NoteEditorMode = NoteEditorMode.LIVE_PREVIEW,
    onModeChanged: ((NoteEditorMode) -> Unit)? = null,
    onToggleChecklistTaskSync: ((checklistText: String, isChecked: Boolean) -> Unit)? = null,
    onConvertChecklistToDirectTask: ((title: String, category: String, priority: String, dueDate: String, dueTimestamp: Long?, reminderMinutesBefore: Int) -> Unit)? = null,
    noteVersions: List<NoteVersion> = emptyList(),
    onRestoreVersion: ((NoteVersion) -> Unit)? = null,
    onCreateLocalCopy: ((NoteVersion) -> Unit)? = null,
    financesEnabled: Boolean = false,
    onInsertFinanceBlock: (() -> Unit)? = null,
    viewModel: com.example.ui.MainViewModel? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val noteLazyListState = rememberLazyListState()

    // Formatting toolbar: fixed at TOP above categories (hides on scroll down, returns on scroll up)
    val preferencesManager = remember(viewModel, context) { viewModel?.preferencesManager ?: PreferencesManager(context) }
    var isTopToolbarVisible by remember { mutableStateOf(true) }
    var topToolbarPrimaryHeightPx by remember { mutableIntStateOf(0) }
    var isToolbarMinimized by remember { mutableStateOf(false) }
    var toolbarItemsOrder by remember { mutableStateOf(preferencesManager.getToolbarOrder()) }

    var title by remember { mutableStateOf(initialNote?.title ?: "") }
    var currentSavedTitle by remember { mutableStateOf(initialNote?.title) }
    val defaultCat = remember(categories) {
        categories.find { it.name.equals("Rascunhos", ignoreCase = true) }?.name
            ?: categories.find { it.name.equals("Geral", ignoreCase = true) }?.name
            ?: categories.firstOrNull()?.name
            ?: "Rascunhos"
    }
    var category by remember {
        mutableStateOf(
            initialNote?.category?.takeIf { cat -> categories.any { it.name.equals(cat, ignoreCase = true) } } ?: defaultCat
        )
    }
    var isPinned by remember { mutableStateOf(initialNote?.isPinned ?: false) }
    var bgUri by remember { mutableStateOf(initialNote?.backgroundImageUri) }
    var bgBlur by remember { mutableStateOf(initialNote?.backgroundBlur ?: 0.5f) }
    var bgBrightness by remember { mutableStateOf(initialNote?.backgroundBrightness ?: 0.6f) }
    var noteColor by remember { mutableStateOf(initialNote?.noteColor) }
    var showColorPickerDialog by remember { mutableStateOf(false) }

    // Unified continuous Markdown document (Obsidian style)
    var editorValue by remember {
        val initialContent = com.example.data.backup.FinanceNoteMarkdownEngine.stripFinanceMarkers(initialNote?.content ?: "")
        mutableStateOf(TextFieldValue(initialContent))
    }
    var editorMode by remember {
        mutableStateOf(initialMode)
    }

    val stickyNoteToolbar by preferencesManager.stickyNoteToolbar.collectAsState(initial = true)
    val bodyFocusRequester = remember { FocusRequester() }
    val isDark = isAppDarkTheme()
    val appThemePrimary = MaterialTheme.colorScheme.primary
    val paperColors = remember(noteColor, isDark, isPinned, appThemePrimary) {
        PaperNotePalette.resolvePaperColors(noteColor, isDark, isPinned, appThemePrimary)
    }
    val resolvedAccentColor = paperColors.accentColor
    val noteColorScheme = MaterialTheme.colorScheme.copy(
        primary = resolvedAccentColor,
        primaryContainer = resolvedAccentColor.copy(alpha = 0.16f),
        onPrimaryContainer = if (isDark) resolvedAccentColor.copy(alpha = 0.95f) else lerp(resolvedAccentColor, Color.Black, 0.35f),
        secondary = resolvedAccentColor
    )
    val isDarkBg = bgUri != null || isDark
    val textColor = if (bgUri != null) Color.White else if (isDark) DarkTextPrimary else Slate900
    val primaryColor = resolvedAccentColor

    // Auto-scroll on typing removed: screen remains stationary while user types.

    // Loaded blurred background bitmap cache
    var processedBackgroundBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var missingMediaItems by remember { mutableStateOf<List<String>>(emptyList()) }

    val isLiteMode = com.example.util.LocalCitraLiteMode.current
    LaunchedEffect(bgUri, bgBlur, isLiteMode) {
        if (!bgUri.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                try {
                    val maxBgDim = if (isLiteMode) {
                        com.example.util.DevicePerformanceHelper.LITE_MAX_IMAGE_DIMENSION_PX
                    } else {
                        1080
                    }
                    val original = MediaStorageHelper.decodeSampledBitmap(
                        context = context,
                        source = bgUri!!,
                        maxDimensionPx = maxBgDim,
                        preferredConfig = Bitmap.Config.RGB_565
                    )
                    if (original != null) {
                        val radius = if (isLiteMode) 0 else (bgBlur * 24).toInt().coerceAtLeast(0)
                        val processed = if (radius > 0) FastBlur.blur(original, radius) else original
                        if (processed !== original && !original.isRecycled) {
                            original.recycle()
                        }
                        processedBackgroundBitmap = processed
                    } else {
                        processedBackgroundBitmap = null
                    }
                } catch (_: Throwable) {
                    processedBackgroundBitmap = null
                }
            }
        } else {
            processedBackgroundBitmap = null
        }
    }

    // Detect any missing media on opening note/pasting without blocking UI thread
    LaunchedEffect(editorValue.text, bgUri, initialNote?.id) {
        val curText = editorValue.text
        kotlinx.coroutines.delay(if (curText.length > 2_500) 900L else 150L)
        withContext(Dispatchers.IO) {
            val missing = mutableListOf<String>()
            if (!bgUri.isNullOrBlank() && !MediaStorageHelper.isMediaFileValid(context, bgUri)) {
                missing.add("Imagem de fundo")
            }
            if (curText.contains("![") || curText.contains("[audio:", ignoreCase = true)) {
                val tokens = ObsidianMarkdownEngine.parseMediaTokens(curText)
                tokens.forEach { token ->
                    if (token.url.isNotBlank() && !MediaStorageHelper.isMediaFileValid(context, token.url)) {
                        val name = token.titleOrAlt.ifBlank { token.url.substringAfterLast('/') }
                        val type = if (token.isAudio) "Áudio" else "Imagem"
                        missing.add("$type: $name")
                    }
                }
            }
            missingMediaItems = missing
        }
    }

    // Automatically download & cache external http/https Markdown image links into Citra Pic (reusing cached copies)
    LaunchedEffect(editorValue.text) {
        val snapshotText = editorValue.text
        val hasPotentialRemoteImage = snapshotText.contains("![") &&
            (snapshotText.contains("http://", ignoreCase = true) || snapshotText.contains("https://", ignoreCase = true))
        if (hasPotentialRemoteImage) {
            kotlinx.coroutines.delay(if (snapshotText.length > 2_500) 900L else 250L)
            val resolvedText = withContext(Dispatchers.IO) {
                MediaStorageHelper.resolveAndDownloadRemoteImages(context, snapshotText)
            }
            if (resolvedText != snapshotText && editorValue.text == snapshotText) {
                val sel = editorValue.selection
                editorValue = editorValue.copy(
                    text = resolvedText,
                    selection = TextRange(
                        sel.start.coerceIn(0, resolvedText.length),
                        sel.end.coerceIn(0, resolvedText.length)
                    )
                )
            }
        }
    }

    // Undo / Redo history
    val undoStack = remember { mutableStateListOf<TextFieldValue>() }
    val redoStack = remember { mutableStateListOf<TextFieldValue>() }
    var lastSnapshotValue by remember { mutableStateOf(editorValue) }
    var lastTypingTime by remember { mutableLongStateOf(0L) }
    var isHistoryApplying by remember { mutableStateOf(false) }

    // Tracking unsaved changes for Save button state (colored when dirty, neutral gray when saved)
    val isUnsavedTemplate = initialNote?.id == 0L
    var lastSavedTitle by remember { mutableStateOf(if (isUnsavedTemplate) "" else initialNote?.title ?: "") }
    var lastSavedContent by remember { mutableStateOf(if (isUnsavedTemplate) "" else initialNote?.content ?: "") }
    var lastSavedCategory by remember { mutableStateOf(initialNote?.category ?: categories.firstOrNull()?.name ?: "Geral") }
    var lastSavedIsPinned by remember { mutableStateOf(initialNote?.isPinned ?: false) }
    var lastSavedBgUri by remember { mutableStateOf(initialNote?.backgroundImageUri) }
    var lastSavedBgBlur by remember { mutableStateOf(initialNote?.backgroundBlur ?: 0.5f) }
    var lastSavedBgBrightness by remember { mutableStateOf(initialNote?.backgroundBrightness ?: 0.6f) }
    var lastSavedNoteColor by remember { mutableStateOf(initialNote?.noteColor) }

    val isDirty = title != lastSavedTitle ||
            editorValue.text != lastSavedContent ||
            category != lastSavedCategory ||
            isPinned != lastSavedIsPinned ||
            bgUri != lastSavedBgUri ||
            bgBlur != lastSavedBgBlur ||
            bgBrightness != lastSavedBgBrightness ||
            noteColor != lastSavedNoteColor

    var saveFeedbackTimestamp by remember { mutableStateOf(0L) }
    val showSaveFeedback = saveFeedbackTimestamp > 0L

    LaunchedEffect(saveFeedbackTimestamp) {
        if (saveFeedbackTimestamp > 0L) {
            kotlinx.coroutines.delay(1000)
            saveFeedbackTimestamp = 0L
        }
    }

    fun pushHistory() {
        val maxHistory = if (editorValue.text.length > 20_000) 15 else 80
        if (undoStack.isEmpty() || undoStack.last().text != editorValue.text) {
            undoStack.add(editorValue)
            while (undoStack.size > maxHistory) undoStack.removeAt(0)
        }
        redoStack.clear()
        lastSnapshotValue = editorValue
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            isHistoryApplying = true
            val current = editorValue
            val prev = undoStack.removeAt(undoStack.lastIndex)
            redoStack.add(current)
            editorValue = prev
            lastSnapshotValue = prev
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            isHistoryApplying = true
            val current = editorValue
            val next = redoStack.removeAt(redoStack.lastIndex)
            undoStack.add(current)
            editorValue = next
            lastSnapshotValue = next
        }
    }

    fun appendToEndOfNote(snippet: String) {
        pushHistory()
        val currentText = editorValue.text
        val newText = if (currentText.isBlank()) {
            snippet
        } else {
            currentText.trimEnd() + "\n\n" + snippet
        }
        editorValue = TextFieldValue(text = newText, selection = TextRange(newText.length))
        coroutineScope.launch {
            kotlinx.coroutines.delay(100)
            val lastIdx = (noteLazyListState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            noteLazyListState.animateScrollToItem(lastIdx)
        }
    }

    LaunchedEffect(initialNote?.id) {
        if (initialNote != null) {
            title = initialNote.title
            category = initialNote.category
            isPinned = initialNote.isPinned
            bgUri = initialNote.backgroundImageUri
            bgBlur = initialNote.backgroundBlur
            bgBrightness = initialNote.backgroundBrightness
            noteColor = initialNote.noteColor
            lastSavedNoteColor = initialNote.noteColor
            val initialTfv = TextFieldValue(initialNote.content)
            editorValue = initialTfv
            lastSnapshotValue = initialTfv
            undoStack.clear()
            redoStack.clear()
        }
    }

    var blockIndexToReplaceForImage by remember { mutableStateOf<Int?>(null) }
    var blockIndexToReplaceForAudio by remember { mutableStateOf<Int?>(null) }
    var fullscreenBlockIndex by remember { mutableStateOf<Int?>(null) }

    val needsReadingBlocks = editorMode == NoteEditorMode.READING ||
        fullscreenBlockIndex != null ||
        blockIndexToReplaceForImage != null ||
        blockIndexToReplaceForAudio != null

    var readingBlocks by remember(initialNote?.id) {
        mutableStateOf(
            if (needsReadingBlocks && editorValue.text.length <= LARGE_NOTE_PARSE_THRESHOLD) {
                SmoothMarkdownConverter.markdownToBlocks(editorValue.text)
            } else {
                emptyList()
            }
        )
    }
    var isParsingReadingBlocks by remember(initialNote?.id) {
        mutableStateOf(needsReadingBlocks && editorValue.text.length > LARGE_NOTE_PARSE_THRESHOLD)
    }

    LaunchedEffect(editorValue.text, needsReadingBlocks) {
        if (!needsReadingBlocks) {
            if (readingBlocks.isNotEmpty()) readingBlocks = emptyList()
            isParsingReadingBlocks = false
            return@LaunchedEffect
        }
        val textSnapshot = editorValue.text
        if (textSnapshot.length <= LARGE_NOTE_PARSE_THRESHOLD) {
            readingBlocks = SmoothMarkdownConverter.markdownToBlocks(textSnapshot)
            isParsingReadingBlocks = false
        } else {
            isParsingReadingBlocks = true
            if (readingBlocks.isNotEmpty()) {
                kotlinx.coroutines.delay(180L)
            }
            val parsed = withContext(Dispatchers.Default) {
                SmoothMarkdownConverter.markdownToBlocks(textSnapshot)
            }
            readingBlocks = parsed
            isParsingReadingBlocks = false
        }
    }

    fun findBlockCharOffset(blockIdx: Int): Int {
        if (readingBlocks.isEmpty() || blockIdx < 0) return 0
        if (blockIdx >= readingBlocks.size) return editorValue.text.length
        val targetBlock = readingBlocks[blockIdx]
        val searchSnippet = when (targetBlock) {
            is HeadingBlock -> targetBlock.text.trim().take(40)
            is TextBlock -> targetBlock.text.trim().take(40)
            is ChecklistBlock -> targetBlock.text.trim().take(40)
            is BulletBlock -> targetBlock.text.trim().take(40)
            is NumberedBlock -> targetBlock.text.trim().take(40)
            is QuoteBlock -> targetBlock.text.trim().take(40)
            is CodeBlock -> targetBlock.code.trim().take(30)
            is MathBlock -> targetBlock.formula.trim().take(30)
            is ImageBlock -> targetBlock.url.trim()
            is AudioBlock -> targetBlock.url.trim()
            is ToggleBlock -> targetBlock.title.trim()
            is CalloutBlock -> targetBlock.text.trim().take(30)
            is TableBlock -> targetBlock.headers.firstOrNull()?.trim() ?: ""
            else -> ""
        }
        if (searchSnippet.isNotEmpty()) {
            val idx = editorValue.text.indexOf(searchSnippet)
            if (idx != -1) return idx
        }
        val ratio = blockIdx.toFloat() / readingBlocks.size.toFloat()
        return (ratio * editorValue.text.length).toInt().coerceIn(0, editorValue.text.length)
    }

    fun updateBlocksAndMarkdown(newBlocks: List<VisualBlock>) {
        pushHistory()
        readingBlocks = newBlocks
        val md = SmoothMarkdownConverter.blocksToMarkdown(newBlocks)
        editorValue = editorValue.copy(text = md)
    }


    DisposableEffect(Unit) {
        onDispose {
            NoteAudioPlaybackManager.stop()
        }
    }

    fun isCompletelyEmpty(): Boolean {
        return title.isBlank() && editorValue.text.isBlank()
    }

    // Debounced background markdown autosave while user edits
    LaunchedEffect(title, editorValue.text) {
        if (isCompletelyEmpty() && initialNote == null) return@LaunchedEffect
        val liveTitle = title.trim().ifBlank { "Sem título" }
        val liveContent = com.example.data.backup.FinanceNoteMarkdownEngine.stripFinanceMarkers(editorValue.text)
        com.example.util.CitraPersistenceQueue.scheduleMarkdownSave(
            context = context,
            title = liveTitle,
            content = liveContent,
            uuid = initialNote?.uuid.orEmpty(),
            oldTitle = currentSavedTitle,
            debounceMs = 900L
        )
    }

    fun saveCurrent(close: Boolean = true, silent: Boolean = false) {
        if (isCompletelyEmpty() && initialNote == null) {
            if (close) onClose()
            return
        }
        val finalTitle = title.trim().ifBlank { "Sem título" }
        val finalContent = com.example.data.backup.FinanceNoteMarkdownEngine.stripFinanceMarkers(editorValue.text)

        // Flush physical .md file asynchronously in serialized NonCancellable IO queue
        com.example.util.CitraPersistenceQueue.flushMarkdownSaveAsync(
            context = context,
            title = finalTitle,
            content = finalContent,
            uuid = initialNote?.uuid.orEmpty(),
            oldTitle = currentSavedTitle
        )
        currentSavedTitle = finalTitle
        lastSavedTitle = finalTitle
        lastSavedContent = finalContent
        lastSavedCategory = category
        lastSavedIsPinned = isPinned
        lastSavedBgUri = bgUri
        lastSavedBgBlur = bgBlur
        lastSavedBgBrightness = bgBrightness
        lastSavedNoteColor = noteColor

        if (close) {
            onSaveAndClose(
                finalTitle,
                finalContent,
                category,
                isPinned,
                bgUri,
                bgBlur,
                bgBrightness,
                noteColor
            )
        } else {
            if (!silent) {
                saveFeedbackTimestamp = System.currentTimeMillis()
                coroutineScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar("Nota salva com sucesso!")
                }
            }
            if (onSaveOnly != null) {
                onSaveOnly(
                    finalTitle,
                    finalContent,
                    category,
                    isPinned,
                    bgUri,
                    bgBlur,
                    bgBrightness,
                    noteColor
                )
            } else {
                onSaveAndClose(
                    finalTitle,
                    finalContent,
                    category,
                    isPinned,
                    bgUri,
                    bgBlur,
                    bgBrightness,
                    noteColor
                )
            }
        }
    }

    fun switchEditorMode(newMode: NoteEditorMode) {
        if (newMode == NoteEditorMode.READING && editorMode != NoteEditorMode.READING) {
            saveCurrent(close = false, silent = true)
        }
        editorMode = newMode
        onModeChanged?.invoke(newMode)
    }

    // Auto-save and pause audio when app is put to background, user switches apps or exits
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                NoteAudioPlaybackManager.pause()
                saveCurrent(close = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        NoteEditorSaveBridge.onSaveOpenNote = {
            saveCurrent(close = false)
        }
        onDispose {
            NoteEditorSaveBridge.onSaveOpenNote = null
        }
    }

    // Auto-save on back press and close editor
    BackHandler {
        saveCurrent(close = true)
    }

    // Link navigation handler (external web links only; internal note links discarded)
    fun handleLinkClick(target: String) {
        val clean = target.trim()
        val isWeb = clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("https://", ignoreCase = true) ||
                clean.startsWith("www.", ignoreCase = true) ||
                (clean.contains(".") && !clean.contains(" "))

        if (isWeb) {
            try {
                val url = if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
                    clean
                } else {
                    "https://$clean"
                }
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
                return
            } catch (_: Exception) {}
        }
    }

    // Media & CitraRecord Audio Recording State
    var isRecordingAudio by remember { mutableStateOf(false) }
    var currentRecorder by remember { mutableStateOf<android.media.MediaRecorder?>(null) }
    var currentRecordingFile by remember { mutableStateOf<File?>(null) }
    var recordingSeconds by remember { mutableStateOf(0) }

    LaunchedEffect(isRecordingAudio) {
        if (isRecordingAudio) {
            recordingSeconds = 0
            while (isRecordingAudio) {
                kotlinx.coroutines.delay(1000)
                recordingSeconds++
            }
        }
    }

    fun startRecording() {
        try {
            val audioFile = MediaStorageHelper.createRecordingFile(context)
            val recorder = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                android.media.MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                android.media.MediaRecorder()
            }
            recorder.apply {
                setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
                setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128000)
                setAudioSamplingRate(44100)
                setOutputFile(audioFile.absolutePath)
                prepare()
                start()
            }
            currentRecorder = recorder
            currentRecordingFile = audioFile
            isRecordingAudio = true
        } catch (e: Exception) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Erro ao iniciar gravação no CitraRecord.")
            }
        }
    }

    fun stopRecording() {
        try {
            currentRecorder?.apply {
                stop()
                release()
            }
            currentRecorder = null
            isRecordingAudio = false

            currentRecordingFile?.let { file ->
                pushHistory()
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                val audioToken = "[audio:CitraRecord_$timeStr](${file.absolutePath})"
                editorValue = ObsidianMarkdownEngine.insertMediaToken(editorValue, audioToken)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Áudio gravado e inserido na nota!")
                }
            }
        } catch (e: Exception) {
            isRecordingAudio = false
            currentRecorder = null
        }
    }

    // Media Pickers
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val savedPath = MediaStorageHelper.saveNoteImage(context, uri)
            if (savedPath != null) {
                pushHistory()
                val imageToken = "![center|100%]($savedPath)"
                editorValue = ObsidianMarkdownEngine.insertMediaToken(editorValue, imageToken)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Imagem anexada com sucesso!")
                }
            }
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val savedPath = MediaStorageHelper.saveNoteAudio(context, uri)
            if (savedPath != null) {
                pushHistory()
                val filename = uri.lastPathSegment?.substringAfterLast('/')?.take(25) ?: "Áudio"
                val audioToken = "[audio:$filename](${savedPath})"
                editorValue = ObsidianMarkdownEngine.insertMediaToken(editorValue, audioToken)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Áudio anexado com sucesso!")
                }
            }
        }
    }

    // Media Replacement State
    var tokenToReplaceForImage by remember { mutableStateOf<MediaTokenInfo?>(null) }
    var tokenToReplaceForAudio by remember { mutableStateOf<MediaTokenInfo?>(null) }
    var pendingReadingMediaReplaceCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }

    val replaceImagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val savedPath = MediaStorageHelper.saveNoteImage(context, uri)
            if (savedPath != null) {
                pushHistory()
                val targetToken = tokenToReplaceForImage
                val targetIdx = blockIndexToReplaceForImage
                val readingCb = pendingReadingMediaReplaceCallback
                if (targetToken != null) {
                    val newToken = ObsidianMarkdownEngine.buildUpdatedImageToken(targetToken, newUrl = savedPath)
                    val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, targetToken, newToken)
                    editorValue = editorValue.copy(text = newText)
                } else if (readingCb != null) {
                    readingCb(savedPath)
                } else if (targetIdx != null && targetIdx in readingBlocks.indices) {
                    val currentBlock = readingBlocks[targetIdx]
                    if (currentBlock is ImageBlock) {
                        val updated = currentBlock.copy(url = savedPath)
                        val list = readingBlocks.toMutableList().apply { set(targetIdx, updated) }
                        updateBlocksAndMarkdown(list)
                    }
                }
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Imagem substituída com sucesso!")
                }
            }
        }
        tokenToReplaceForImage = null
        blockIndexToReplaceForImage = null
        pendingReadingMediaReplaceCallback = null
    }

    val replaceAudioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val savedPath = MediaStorageHelper.saveNoteAudio(context, uri)
            if (savedPath != null) {
                pushHistory()
                val targetToken = tokenToReplaceForAudio
                val targetIdx = blockIndexToReplaceForAudio
                val readingCb = pendingReadingMediaReplaceCallback
                if (targetToken != null) {
                    val newToken = ObsidianMarkdownEngine.buildUpdatedAudioToken(targetToken, newUrl = savedPath)
                    val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, targetToken, newToken)
                    editorValue = editorValue.copy(text = newText)
                } else if (readingCb != null) {
                    readingCb(savedPath)
                } else if (targetIdx != null && targetIdx in readingBlocks.indices) {
                    val currentBlock = readingBlocks[targetIdx]
                    if (currentBlock is AudioBlock) {
                        val updated = currentBlock.copy(url = savedPath)
                        val list = readingBlocks.toMutableList().apply { set(targetIdx, updated) }
                        updateBlocksAndMarkdown(list)
                    }
                }
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Áudio substituído com sucesso!")
                }
            }
        }
        tokenToReplaceForAudio = null
        blockIndexToReplaceForAudio = null
        pendingReadingMediaReplaceCallback = null
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startRecording()
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Permissão de gravação de áudio negada.")
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val permanentBg = MediaStorageHelper.saveNoteBackground(context, uri)
            if (permanentBg != null) {
                bgUri = permanentBg
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Imagem de fundo salva com sucesso!")
                }
            } else {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Falha ao salvar imagem de fundo permanente.")
                }
            }
        }
    }

    // Dialog & Menu visibility states
    var showMenu by remember { mutableStateOf(false) }
    var showTitlesMenu by remember { mutableStateOf(false) }
    var showListStyleMenu by remember { mutableStateOf(false) }
    var showCalloutMenu by remember { mutableStateOf(false) }
    var showLinkDialog by remember { mutableStateOf(false) }
    var showFindReplaceDialog by remember { mutableStateOf(false) }
    var showLinkToEntityDialog by remember { mutableStateOf(false) }
    var showBgSettingsSheet by remember { mutableStateOf(false) }
    var showAdvancedToolbar by remember { mutableStateOf(false) }
    var checklistItemToConvert by remember { mutableStateOf<String?>(null) }
    var fullscreenImageUrl by remember { mutableStateOf<String?>(null) }
    var showCreateTableDialog by remember { mutableStateOf(false) }
    var showAudioExportWarningDialog by remember { mutableStateOf(false) }
    var showVersionHistoryDialog by remember { mutableStateOf(false) }
    var showPaginationMenu by remember { mutableStateOf(false) }
    var notePaginationType by remember(initialNote?.id) {
        mutableStateOf(
            when {
                initialNote?.content?.contains("<!-- citra:pagination:roman -->") == true -> NotePaginationType.ROMAN
                initialNote?.content?.contains("<!-- citra:pagination:arabic -->") == true -> NotePaginationType.ARABIC
                else -> NotePaginationType.NONE
            }
        )
    }

    // Parse active media tokens for interactive widgets in Live Preview (offloaded for large notes)
    var parsedMediaTokens by remember(initialNote?.id) {
        mutableStateOf(
            if (editorValue.text.length <= LARGE_NOTE_PARSE_THRESHOLD) {
                ObsidianMarkdownEngine.parseMediaTokens(editorValue.text)
            } else {
                emptyList()
            }
        )
    }
    var hasCompletedInitialMediaParse by remember(initialNote?.id) {
        mutableStateOf(editorValue.text.length <= LARGE_NOTE_PARSE_THRESHOLD)
    }
    LaunchedEffect(editorValue.text) {
        val textSnapshot = editorValue.text
        if (textSnapshot.length <= LARGE_NOTE_PARSE_THRESHOLD) {
            parsedMediaTokens = ObsidianMarkdownEngine.parseMediaTokens(textSnapshot)
            hasCompletedInitialMediaParse = true
        } else {
            val mayContainMedia = textSnapshot.contains("![") ||
                textSnapshot.contains("[audio:", ignoreCase = true)
            if (!mayContainMedia) {
                if (parsedMediaTokens.isNotEmpty()) parsedMediaTokens = emptyList()
                hasCompletedInitialMediaParse = true
            } else {
                if (hasCompletedInitialMediaParse) {
                    kotlinx.coroutines.delay(280L)
                }
                val parsed = withContext(Dispatchers.Default) {
                    ObsidianMarkdownEngine.parseMediaTokens(textSnapshot)
                }
                parsedMediaTokens = parsed
                hasCompletedInitialMediaParse = true
            }
        }
    }

    val sortedMediaTokens = remember(parsedMediaTokens) {
        parsedMediaTokens.sortedBy { it.startOffset }
    }
    val useVirtualizedEditChunks = editorValue.text.length > VIRTUALIZED_EDIT_TEXT_THRESHOLD ||
        sortedMediaTokens.size > VIRTUALIZED_EDIT_MEDIA_THRESHOLD

    val chunkIdGen = remember(initialNote?.id) {
        object {
            var nextId = 1L
            fun next(): Long = nextId++
        }
    }
    val anchoredChunkCache = remember(initialNote?.id) {
        object {
            var textSnapshot: String = ""
            var mediaMatches: List<String> = emptyList()
            var chunks: List<EditorChunk> = emptyList()
        }
    }
    val editFlowItems = remember(editorValue.text, sortedMediaTokens, editorMode, useVirtualizedEditChunks) {
        if (editorMode != NoteEditorMode.LIVE_PREVIEW || !useVirtualizedEditChunks) {
            emptyList()
        } else {
            val (reconciledChunks, newMediaMatches) = reconcileAnchoredChunks(
                oldText = anchoredChunkCache.textSnapshot,
                oldChunks = anchoredChunkCache.chunks,
                oldMediaMatches = anchoredChunkCache.mediaMatches,
                newText = editorValue.text,
                newTokens = sortedMediaTokens,
                nextChunkId = { chunkIdGen.next() }
            )
            anchoredChunkCache.textSnapshot = editorValue.text
            anchoredChunkCache.mediaMatches = newMediaMatches
            anchoredChunkCache.chunks = reconciledChunks
            buildLivePreviewFlowItems(reconciledChunks, sortedMediaTokens)
        }
    }
    val contentStartIndex = if (editorMode != NoteEditorMode.READING) 4 else 3

    // Universal file import launcher (converts HTML, TXT, JSON, CITRADOC, TEX, MD to Markdown)
    val mdImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val filename = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIdx != -1 && cursor.moveToFirst()) cursor.getString(nameIdx) else null
                } ?: (uri.lastPathSegment ?: "documento.md")

                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val rawText = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val markdownText = CitraDocsFileManager.convertContentToMarkdown(filename, rawText)
                    val persistedText = MediaStorageHelper.processAndPersistImportedNoteMedia(context, markdownText)
                    pushHistory()
                    editorValue = TextFieldValue(persistedText, selection = TextRange(persistedText.length))
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Ficheiro importado e convertido em Markdown!")
                    }
                }
            } catch (e: Exception) {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Falha ao importar ficheiro.")
                }
            }
        }
    }

    MaterialTheme(colorScheme = noteColorScheme) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = if (bgUri != null) Color.Black else MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (editorMode == NoteEditorMode.READING) {
                FloatingActionButton(
                    onClick = { switchEditorMode(NoteEditorMode.LIVE_PREVIEW) },
                    containerColor = primaryColor,
                    contentColor = Color.White,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .testTag("reading_mode_edit_fab")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Modo Edição"
                    )
                }
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (bgUri != null) Color.Transparent else MaterialTheme.colorScheme.background,
                    titleContentColor = textColor,
                    navigationIconContentColor = textColor,
                    actionIconContentColor = textColor
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Mode selector pill (Edição & Leitura): theme color bg + crisp white text/icon in light and dark modes
                        val modePillBg = if (appThemePrimary.luminance() > 0.50f) {
                            lerp(appThemePrimary, Color.Black, 0.28f)
                        } else {
                            appThemePrimary
                        }
                        Surface(
                            shape = CircleShape,
                            color = modePillBg,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    val newMode = if (editorMode == NoteEditorMode.LIVE_PREVIEW) {
                                        NoteEditorMode.READING
                                    } else {
                                        NoteEditorMode.LIVE_PREVIEW
                                    }
                                    switchEditorMode(newMode)
                                }
                                .testTag("note_editor_mode_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (editorMode == NoteEditorMode.LIVE_PREVIEW) {
                                        Icons.Default.Edit
                                    } else {
                                        Icons.AutoMirrored.Filled.MenuBook
                                    },
                                    contentDescription = editorMode.label,
                                    modifier = Modifier.size(16.dp),
                                    tint = Color.White
                                )
                                Text(
                                    text = editorMode.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = Color.White
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { saveCurrent(close = true) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar e Salvar",
                            tint = if (isDarkBg) Color.White else textColor
                        )
                    }
                },
                actions = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { undo() },
                            enabled = undoStack.isNotEmpty(),
                            modifier = Modifier.size(42.dp).testTag("note_editor_undo_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Desfazer",
                                modifier = Modifier.size(23.dp),
                                tint = when {
                                    undoStack.isNotEmpty() -> if (isDarkBg) Color.White else primaryColor
                                    isDarkBg -> Color.White.copy(alpha = 0.4f)
                                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                }
                            )
                        }

                        IconButton(
                            onClick = { redo() },
                            enabled = redoStack.isNotEmpty(),
                            modifier = Modifier.size(42.dp).testTag("note_editor_redo_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Redo,
                                contentDescription = "Refazer",
                                modifier = Modifier.size(23.dp),
                                tint = when {
                                    redoStack.isNotEmpty() -> if (isDarkBg) Color.White else primaryColor
                                    isDarkBg -> Color.White.copy(alpha = 0.4f)
                                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                }
                            )
                        }

                        // Note Color Button
                        IconButton(
                            onClick = { showColorPickerDialog = true },
                            modifier = Modifier.size(42.dp).testTag("note_editor_color_btn")
                        ) {
                            val activeColorOpt = PaperNotePalette.findColorOption(noteColor, appThemePrimary)
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Palette,
                                    contentDescription = "Cor da Nota",
                                    modifier = Modifier.size(23.dp),
                                    tint = if (isDarkBg) Color.White else textColor
                                )
                                if (noteColor != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .align(Alignment.BottomEnd)
                                            .background(activeColorOpt.primaryColor, CircleShape)
                                            .border(1.dp, Color.White, CircleShape)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { saveCurrent(close = false) },
                            modifier = Modifier.size(42.dp).testTag("note_editor_save_btn")
                        ) {
                            if (showSaveFeedback) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Salvo!",
                                    modifier = Modifier.size(24.dp),
                                    tint = Color(0xFF2E7D32)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Save,
                                    contentDescription = "Salvar",
                                    modifier = Modifier.size(24.dp),
                                    tint = when {
                                        isDirty -> if (isDarkBg) Color.White else primaryColor
                                        isDarkBg -> Color.White.copy(alpha = 0.45f)
                                        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                    }
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier.size(42.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Mais Opções",
                                    modifier = Modifier.size(23.dp),
                                    tint = if (isDarkBg) Color.White else textColor
                                )
                            }

                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                DropdownMenuItem(
                                    text = { Text(if (isPinned) "Desafixar nota" else "Fixar nota no topo") },
                                    leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
                                    onClick = {
                                        isPinned = !isPinned
                                        showMenu = false
                                    }
                                )

                            DropdownMenuItem(
                                text = { Text("Imagem de fundo") },
                                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    if (bgUri == null) {
                                        photoPickerLauncher.launch(
                                            androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    } else {
                                        showBgSettingsSheet = true
                                    }
                                }
                            )

                            if (financesEnabled && onInsertFinanceBlock != null) {
                                DropdownMenuItem(
                                    text = { Text("Inserir bloco de finanças") },
                                    leadingIcon = { Icon(Icons.Default.TableChart, contentDescription = null, tint = primaryColor) },
                                    onClick = {
                                        showMenu = false
                                        onInsertFinanceBlock()
                                    }
                                )
                            }

                            HorizontalDivider()

                            // EXPORT MENU OPTIONS (DOCX, PDF, MD, TXT, HTML, Image Card)
                            DropdownMenuItem(
                                text = { Text("Exportar em Word (.docx)") },
                                leadingIcon = { Icon(Icons.Default.Article, contentDescription = null, tint = primaryColor) },
                                onClick = {
                                    showMenu = false
                                    val blocks = SmoothMarkdownConverter.markdownToBlocks(editorValue.text)
                                    val uri = NoteExportHelper.exportToDocx(context, title, category, blocks, primaryColor.toArgb(), notePaginationType)
                                    NoteExportHelper.shareUri(context, uri, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Exportar Nota em Word (.docx)")
                                }
                            )

                            DropdownMenuItem(
                                text = { Text("Exportar em PDF (.pdf)") },
                                leadingIcon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = RedAction) },
                                onClick = {
                                    showMenu = false
                                    val blocks = SmoothMarkdownConverter.markdownToBlocks(editorValue.text)
                                    val uri = NoteExportHelper.exportToPdf(context, title, category, blocks, primaryColor.toArgb(), notePaginationType)
                                    NoteExportHelper.shareUri(context, uri, "application/pdf", "Exportar Nota em PDF")
                                }
                            )

                            DropdownMenuItem(
                                text = { Text("Exportar em Markdown (.md)") },
                                leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    val blocks = SmoothMarkdownConverter.markdownToBlocks(editorValue.text)
                                    val uri = NoteExportHelper.exportToMdFile(context, title, blocks)
                                    NoteExportHelper.shareUri(context, uri, "text/markdown", "Exportar Nota (.md)")
                                }
                            )

                            DropdownMenuItem(
                                text = { Text("Exportar em Texto Puro (.txt)") },
                                leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    val blocks = SmoothMarkdownConverter.markdownToBlocks(editorValue.text)
                                    val uri = NoteExportHelper.exportToTxtFile(context, title, category, blocks)
                                    NoteExportHelper.shareUri(context, uri, "text/plain", "Exportar Nota (.txt)")
                                }
                            )

                            DropdownMenuItem(
                                text = { Text("Exportar Página Web (.html)") },
                                leadingIcon = { Icon(Icons.Default.Html, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    val blocks = SmoothMarkdownConverter.markdownToBlocks(editorValue.text)
                                    val hasAudio = blocks.any { it is AudioBlock && it.url.isNotBlank() }
                                    if (hasAudio) {
                                        showAudioExportWarningDialog = true
                                    } else {
                                        val uri = NoteExportHelper.exportToHtmlFile(context, title, category, blocks, primaryColor.toArgb())
                                        NoteExportHelper.shareUri(context, uri, "text/html", "Exportar Página Web (.html)")
                                    }
                                }
                            )

                            DropdownMenuItem(
                                text = { Text("Compartilhar como Imagem (Card)") },
                                leadingIcon = { Icon(Icons.Default.Photo, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    val blocks = SmoothMarkdownConverter.markdownToBlocks(editorValue.text)
                                    val uri = NoteExportHelper.shareAsImage(context, title, category, blocks, primaryColor.toArgb())
                                    NoteExportHelper.shareUri(context, uri, "image/png", "Compartilhar Imagem da Nota")
                                }
                            )

                            DropdownMenuItem(
                                text = { Text("Converter Checklist em Tarefa ⚡") },
                                leadingIcon = { Icon(Icons.Default.Checklist, contentDescription = null, tint = primaryColor) },
                                onClick = {
                                    showMenu = false
                                    val lines = editorValue.text.lines()
                                    val checklistLine = lines.firstOrNull { it.trim().startsWith("- [ ]") || it.trim().startsWith("* [ ]") }
                                        ?: lines.firstOrNull { it.trim().startsWith("- [x]") || it.trim().startsWith("* [x]") }
                                    val extracted = if (checklistLine != null) {
                                        checklistLine.trim().substring(5).removePrefix("~~").removeSuffix("~~").trim()
                                    } else {
                                        editorValue.text.take(60).trim().ifBlank { title.ifBlank { "Minha Tarefa" } }
                                    }
                                    checklistItemToConvert = extracted
                                }
                            )

                            HorizontalDivider()

                            DropdownMenuItem(
                                text = { Text("Importar ficheiro (.md, .txt, .json, .html, .tex)") },
                                leadingIcon = { Icon(Icons.Default.FileUpload, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    mdImportLauncher.launch("*/*")
                                }
                            )

                            if (noteVersions.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Histórico de Versões (${noteVersions.size})") },
                                    leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showVersionHistoryDialog = true
                                    }
                                )
                            }

                            if (onDelete != null) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Mover para Lixeira", color = RedAction) },
                                    leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = RedAction) },
                                    onClick = {
                                        showMenu = false
                                        onDelete()
                                    }
                                )
                            }
                        }
                    }
                }
            }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
        ) {
            // Background Image layer (if enabled)
            if (processedBackgroundBitmap != null) {
                Image(
                    bitmap = processedBackgroundBitmap!!.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                val noteLiteScrimBoost = if (isLiteMode && bgBlur > 0f) (bgBlur * 0.14f) else 0f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = (1f - bgBrightness + noteLiteScrimBoost).coerceIn(0.1f, 0.9f)))
                )
            }

            val density = LocalDensity.current

            LaunchedEffect(noteLazyListState, editorMode, stickyNoteToolbar) {
                isTopToolbarVisible = true
                if (editorMode == NoteEditorMode.READING || stickyNoteToolbar) {
                    return@LaunchedEffect
                }
                var prevIndex = noteLazyListState.firstVisibleItemIndex
                var prevOffset = noteLazyListState.firstVisibleItemScrollOffset
                snapshotFlow {
                    noteLazyListState.firstVisibleItemIndex to noteLazyListState.firstVisibleItemScrollOffset
                }.collect { (curIndex, curOffset) ->
                    if (curIndex == 0 && curOffset <= 6) {
                        isTopToolbarVisible = true
                    } else {
                        val scrolledDown = curIndex > prevIndex ||
                            (curIndex == prevIndex && (curOffset - prevOffset) > 10)
                        val scrolledUp = curIndex < prevIndex ||
                            (curIndex == prevIndex && (curOffset - prevOffset) < -4)
                        if (scrolledDown) {
                            isTopToolbarVisible = false
                        } else if (scrolledUp) {
                            isTopToolbarVisible = true
                        }
                    }
                    prevIndex = curIndex
                    prevOffset = curOffset
                }
            }

            var noteHeadingCandidates by remember(initialNote?.id) {
                mutableStateOf(
                    if (editorValue.text.length <= LARGE_NOTE_PARSE_THRESHOLD) {
                        extractMarkdownHeadings(editorValue.text)
                    } else {
                        emptyList()
                    }
                )
            }
            var hasCompletedInitialHeadingsParse by remember(initialNote?.id) {
                mutableStateOf(editorValue.text.length <= LARGE_NOTE_PARSE_THRESHOLD)
            }
            LaunchedEffect(editorValue.text) {
                val textSnapshot = editorValue.text
                if (textSnapshot.length <= LARGE_NOTE_PARSE_THRESHOLD) {
                    noteHeadingCandidates = extractMarkdownHeadings(textSnapshot)
                    hasCompletedInitialHeadingsParse = true
                } else {
                    if (hasCompletedInitialHeadingsParse) {
                        kotlinx.coroutines.delay(300L)
                    }
                    val parsed = withContext(Dispatchers.Default) {
                        extractMarkdownHeadings(textSnapshot)
                    }
                    noteHeadingCandidates = parsed
                    hasCompletedInitialHeadingsParse = true
                }
            }

            val topClearancePx = with(density) {
                if (editorMode != NoteEditorMode.READING && isTopToolbarVisible && topToolbarPrimaryHeightPx > 0) {
                    topToolbarPrimaryHeightPx.toFloat() + 12.dp.toPx()
                } else {
                    16.dp.toPx()
                }
            }

            val readingHeadingBlockIndices = remember(readingBlocks, noteHeadingCandidates) {
                val map = HashMap<String, Int>()
                if (readingBlocks.isEmpty() || noteHeadingCandidates.isEmpty()) return@remember map
                var cursor = 0
                for ((bIdx, b) in readingBlocks.withIndex()) {
                    val blockTitle = when (b) {
                        is HeadingBlock -> stripInlineMarkdownForNav(b.text)
                        is ToggleBlock -> stripInlineMarkdownForNav(b.title)
                        else -> null
                    }
                    if (!blockTitle.isNullOrEmpty() && cursor < noteHeadingCandidates.size) {
                        val matchedIdx = (cursor until noteHeadingCandidates.size).firstOrNull { i ->
                            noteHeadingCandidates[i].title.equals(blockTitle, ignoreCase = true)
                        } ?: cursor
                        map[noteHeadingCandidates[matchedIdx].id] = bIdx
                        cursor = matchedIdx + 1
                    }
                }
                map
            }

            val totalLazyItems = when (editorMode) {
                NoteEditorMode.READING -> {
                    val bodyCount = if (readingBlocks.isEmpty() && editorValue.text.isNotBlank()) 1 else readingBlocks.size
                    contentStartIndex + bodyCount + 1
                }
                NoteEditorMode.LIVE_PREVIEW -> {
                    val bodyCount = if (useVirtualizedEditChunks) editFlowItems.size else 1
                    contentStartIndex + bodyCount + 1
                }
            }

            val noteHeadings = remember(
                noteHeadingCandidates,
                editorMode,
                readingHeadingBlockIndices,
                readingBlocks.size,
                editFlowItems,
                useVirtualizedEditChunks,
                editorValue.text.length,
                contentStartIndex,
                totalLazyItems
            ) {
                val totalLen = editorValue.text.length.coerceAtLeast(1)
                val maxItemIdx = (totalLazyItems - 1).coerceAtLeast(1)
                noteHeadingCandidates.map { cand ->
                    val targetItemIdx = when (editorMode) {
                        NoteEditorMode.READING -> {
                            val bIdx = readingHeadingBlockIndices[cand.id]
                            if (bIdx != null) contentStartIndex + bIdx else contentStartIndex
                        }
                        NoteEditorMode.LIVE_PREVIEW -> {
                            if (!useVirtualizedEditChunks || editFlowItems.isEmpty()) {
                                contentStartIndex
                            } else {
                                val flowIdx = editFlowItems.indexOfFirst { item ->
                                    item is LivePreviewFlowItem.TextChunkItem &&
                                        cand.charOffset in item.chunk.start..item.chunk.end
                                }.let { found ->
                                    if (found >= 0) found
                                    else editFlowItems.indexOfFirst { item ->
                                        item is LivePreviewFlowItem.TextChunkItem && cand.charOffset <= item.chunk.end
                                    }.coerceAtLeast(0)
                                }
                                contentStartIndex + flowIdx
                            }
                        }
                    }.coerceIn(0, totalLazyItems.coerceAtLeast(1) - 1)

                    val scrollFrac = if (editorMode == NoteEditorMode.READING && readingBlocks.isNotEmpty()) {
                        (targetItemIdx.toFloat() / maxItemIdx.toFloat()).coerceIn(0f, 1f)
                    } else {
                        (cand.charOffset.toFloat() / totalLen.toFloat()).coerceIn(0f, 1f)
                    }
                    DocumentHeadingItem(
                        id = cand.id,
                        title = cand.title,
                        level = cand.level,
                        scrollFraction = scrollFrac,
                        pageIndex = targetItemIdx,
                        pageScrollOffsetPx = 0,
                        charOffset = cand.charOffset
                    )
                }
            }

            // Editorial Timestamp & Reading Pulse (computed outside LazyColumn so scroll recycling doesn't re-run it)
            var wordCount by remember(initialNote?.id) {
                mutableIntStateOf(countWordsFast(editorValue.text))
            }
            LaunchedEffect(editorValue.text) {
                val currentText = editorValue.text
                if (currentText.length <= 2_500) {
                    wordCount = countWordsFast(currentText)
                } else {
                    kotlinx.coroutines.delay(350L)
                    wordCount = withContext(Dispatchers.Default) { countWordsFast(currentText) }
                }
            }
            val readMinutes = remember(wordCount) {
                (wordCount / 180).coerceAtLeast(1)
            }
            val formattedTimestamp = remember(initialNote?.updatedAt) {
                val ts = initialNote?.updatedAt ?: System.currentTimeMillis()
                java.text.SimpleDateFormat("d 'de' MMMM, HH:mm", java.util.Locale("pt", "BR")).format(java.util.Date(ts))
            }

            fun commitLivePreviewEdit(curText: String, newVal: TextFieldValue) {
                if (newVal.text != curText) {
                    val now = System.currentTimeMillis()
                    val textDiff = kotlin.math.abs(newVal.text.length - curText.length)
                    val isWordBoundary = newVal.text.endsWith(" ") || newVal.text.endsWith("\n") ||
                        newVal.text.endsWith(".") || newVal.text.endsWith(",") ||
                        newVal.text.endsWith(";") || newVal.text.endsWith(":")
                    val isTimeElapsed = (now - lastTypingTime) > 600L
                    val isLargeChange = textDiff > 1

                    if (undoStack.isEmpty() || isWordBoundary || isTimeElapsed || isLargeChange) {
                        val maxHistory = if (newVal.text.length > 20_000) 15 else 80
                        if (undoStack.isEmpty() || undoStack.last().text != curText) {
                            undoStack.add(editorValue)
                            while (undoStack.size > maxHistory) undoStack.removeAt(0)
                        }
                        redoStack.clear()
                        lastSnapshotValue = newVal
                    }
                    lastTypingTime = now

                    if (textDiff in 1..6 && onToggleChecklistTaskSync != null) {
                        val nPos = newVal.selection.start.coerceIn(0, newVal.text.length)
                        val nLineStart = if (nPos == 0) 0 else newVal.text.lastIndexOf('\n', nPos - 1).let { if (it == -1) 0 else it + 1 }
                        val nLineEnd = newVal.text.indexOf('\n', nLineStart).let { if (it == -1) newVal.text.length else it }
                        val nTrim = newVal.text.substring(nLineStart, nLineEnd).trim()
                        val nChecked = nTrim.startsWith("- [x]", ignoreCase = true) || nTrim.startsWith("* [x]", ignoreCase = true)
                        val nUnchecked = nTrim.startsWith("- [ ]") || nTrim.startsWith("* [ ]")
                        if (nChecked || nUnchecked) {
                            val oPos = editorValue.selection.start.coerceIn(0, curText.length)
                            val oLineStart = if (oPos == 0) 0 else curText.lastIndexOf('\n', oPos - 1).let { if (it == -1) 0 else it + 1 }
                            val oLineEnd = curText.indexOf('\n', oLineStart).let { if (it == -1) curText.length else it }
                            val oTrim = curText.substring(oLineStart, oLineEnd).trim()
                            val oChecked = oTrim.startsWith("- [x]", ignoreCase = true) || oTrim.startsWith("* [x]", ignoreCase = true)
                            val oUnchecked = oTrim.startsWith("- [ ]") || oTrim.startsWith("* [ ]")
                            if (oUnchecked && nChecked) {
                                val taskText = nTrim.substring(5).removePrefix("~~").removeSuffix("~~").trim()
                                onToggleChecklistTaskSync.invoke(taskText, true)
                            } else if (oChecked && nUnchecked) {
                                val taskText = nTrim.substring(5).removePrefix("~~").removeSuffix("~~").trim()
                                onToggleChecklistTaskSync.invoke(taskText, false)
                            }
                        }
                    }
                }
                editorValue = newVal
            }

            fun deleteLeadingSplitChar(splitOffset: Int) {
                val curText = editorValue.text
                if (splitOffset <= 0 || splitOffset > curText.length) return
                pushHistory()
                val merged = curText.removeRange(splitOffset - 1, splitOffset)
                val newCursor = (splitOffset - 1).coerceIn(0, merged.length)
                editorValue = TextFieldValue(merged, TextRange(newCursor, newCursor))
            }

            @Composable
            fun RenderReadingBlock(
                block: VisualBlock,
                rootIndex: Int,
                depth: Int,
                onUpdateCurrentBlock: (VisualBlock) -> Unit,
                onDeleteCurrentBlock: () -> Unit,
                onRequestCustomReplace: (((String) -> Unit)) -> Unit
            ) {
                when (block) {
                    is HeadingBlock -> {
                        val (fontSize, fontWeight) = when (block.level) {
                            1 -> 24.sp to FontWeight.Bold
                            2 -> 20.sp to FontWeight.Bold
                            3 -> 17.sp to FontWeight.SemiBold
                            4 -> 15.sp to FontWeight.SemiBold
                            else -> 14.sp to FontWeight.SemiBold
                        }
                        val headingColor = if (block.level <= 2) {
                            MaterialTheme.colorScheme.primary
                        } else if (isDarkBg) {
                            Color.White
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                        val annotated = remember(block.text, isDarkBg, primaryColor) {
                            InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = primaryColor)
                        }
                        Text(
                            text = annotated,
                            fontSize = fontSize,
                            fontWeight = fontWeight,
                            color = headingColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        )
                    }

                    is TextBlock -> {
                        if (block.text.isEmpty()) {
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(18.dp)
                            )
                        } else {
                            var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                            val annotated = remember(block.text, isDarkBg, primaryColor) {
                                InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = primaryColor)
                            }
                            val hasLinks = remember(annotated) {
                                annotated.getStringAnnotations("LINK", 0, annotated.length).isNotEmpty()
                            }
                            Text(
                                text = annotated,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = if (isDarkBg) Color.White else MaterialTheme.colorScheme.onSurface,
                                    lineHeight = 22.sp
                                ),
                                onTextLayout = { layoutResult = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .then(
                                        if (hasLinks) {
                                            Modifier.pointerInput(block.text) {
                                                detectTapGestures(
                                                    onTap = { pos ->
                                                        val offset = layoutResult?.getOffsetForPosition(pos) ?: -1
                                                        val links = if (offset != -1) annotated.getStringAnnotations("LINK", offset, offset) else emptyList()
                                                        if (links.isNotEmpty()) {
                                                            handleLinkClick(links.first().item)
                                                        }
                                                    }
                                                )
                                            }
                                        } else Modifier
                                    )
                            )
                        }
                    }

                    is ChecklistBlock -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = block.isChecked,
                                onCheckedChange = { checked ->
                                    onUpdateCurrentBlock(block.copy(isChecked = checked))
                                    onToggleChecklistTaskSync?.invoke(block.text, checked)
                                },
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val annotated = remember(block.text, isDarkBg, primaryColor) {
                                InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = primaryColor)
                            }
                            Text(
                                text = annotated,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    textDecoration = if (block.isChecked) TextDecoration.LineThrough else null,
                                    color = if (block.isChecked) {
                                        if (isDarkBg) Color.White.copy(alpha = 0.65f) else Color.Gray
                                    } else {
                                        if (isDarkBg) Color.White else MaterialTheme.colorScheme.onSurface
                                    }
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is BulletBlock -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "•",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 8.dp, start = 4.dp)
                            )
                            val annotated = remember(block.text, isDarkBg, primaryColor) {
                                InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = primaryColor)
                            }
                            Text(
                                text = annotated,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = if (isDarkBg) Color.White else MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is NumberedBlock -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = block.marker,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 8.dp, start = 4.dp)
                            )
                            val annotated = remember(block.text, isDarkBg, primaryColor) {
                                InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = primaryColor)
                            }
                            Text(
                                text = annotated,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = if (isDarkBg) Color.White else MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is QuoteBlock -> {
                        Surface(
                            shape = RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp),
                            color = if (isDarkBg) Color.White.copy(alpha = 0.06f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .height(32.dp)
                                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                val annotated = remember(block.text, isDarkBg, primaryColor) {
                                    InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = primaryColor)
                                }
                                Text(
                                    text = annotated,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontStyle = FontStyle.Italic,
                                        color = if (isDarkBg) Color.White else MaterialTheme.colorScheme.onSurface
                                    )
                                )
                            }
                        }
                    }

                    is TableBlock -> {
                        ExcelTableEditor(
                            block = block,
                            isDarkBg = isDarkBg,
                            onUpdate = onUpdateCurrentBlock,
                            onDelete = onDeleteCurrentBlock
                        )
                    }

                    is CalloutBlock -> {
                        val (bgColor, borderColor, icon, titleText) = when (block.type) {
                            "tip" -> listOf(Color(0xFFECFDF5), Color(0xFF10B981), Icons.Default.Lightbulb, "DICA")
                            "warning" -> listOf(Color(0xFFFFFBEB), Color(0xFFF59E0B), Icons.Default.Warning, "AVISO")
                            "important" -> listOf(Color(0xFFFEF2F2), Color(0xFFEF4444), Icons.Default.Error, "IMPORTANTE")
                            else -> listOf(Color(0xFFEFF6FF), Color(0xFF3B82F6), Icons.Default.Info, "INFO")
                        }
                        val bg = bgColor as Color
                        val border = borderColor as Color
                        val ic = icon as androidx.compose.ui.graphics.vector.ImageVector
                        val label = titleText as String

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isDarkBg) bg.copy(alpha = 0.15f) else bg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.5.dp, border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(ic, contentDescription = null, tint = border, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(label, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = border)
                                }
                                if (block.text.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val annotated = remember(block.text, isDarkBg, primaryColor) {
                                        InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = primaryColor)
                                    }
                                    Text(
                                        text = annotated,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = if (isDarkBg) Color.White else Color(0xFF1E293B)
                                        )
                                    )
                                }
                            }
                        }
                    }

                    is ToggleBlock -> {
                        var isExpanded by remember(block.id) { mutableStateOf(block.isExpanded) }
                        val innerBlocks = remember(block.content) {
                            if (depth < 3 && block.content.isNotBlank()) {
                                SmoothMarkdownConverter.markdownToBlocks(block.content)
                            } else {
                                emptyList()
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isDarkBg) Color.White.copy(alpha = 0.05f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { isExpanded = !isExpanded },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = block.title.ifBlank { "Recolhível" },
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = if (isDarkBg) Color.White else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                AnimatedVisibility(visible = isExpanded) {
                                    Column(
                                        modifier = Modifier.padding(start = 12.dp, top = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (innerBlocks.isNotEmpty() && depth < 3) {
                                            innerBlocks.forEachIndexed { innerIdx, innerBlock ->
                                                RenderReadingBlock(
                                                    block = innerBlock,
                                                    rootIndex = rootIndex,
                                                    depth = depth + 1,
                                                    onUpdateCurrentBlock = { updatedInner ->
                                                        val updatedList = innerBlocks.toMutableList().apply { set(innerIdx, updatedInner) }
                                                        val newContent = SmoothMarkdownConverter.blocksToMarkdown(updatedList)
                                                        onUpdateCurrentBlock(block.copy(content = newContent))
                                                    },
                                                    onDeleteCurrentBlock = {
                                                        val updatedList = innerBlocks.toMutableList().apply { removeAt(innerIdx) }
                                                        val newContent = SmoothMarkdownConverter.blocksToMarkdown(updatedList)
                                                        onUpdateCurrentBlock(block.copy(content = newContent))
                                                    },
                                                    onRequestCustomReplace = { replaceUrlUpdater ->
                                                        pendingReadingMediaReplaceCallback = { newUrl ->
                                                            val updatedList = innerBlocks.toMutableList().apply {
                                                                val cur = get(innerIdx)
                                                                set(innerIdx, when (cur) {
                                                                    is ImageBlock -> cur.copy(url = newUrl)
                                                                    is AudioBlock -> cur.copy(url = newUrl)
                                                                    else -> cur
                                                                })
                                                            }
                                                            val newContent = SmoothMarkdownConverter.blocksToMarkdown(updatedList)
                                                            onUpdateCurrentBlock(block.copy(content = newContent))
                                                        }
                                                        replaceUrlUpdater("")
                                                    }
                                                )
                                            }
                                        } else if (block.content.isNotBlank()) {
                                            val annotated = remember(block.content, isDarkBg, primaryColor) {
                                                InlineMarkdownHelper.parseInlineFormatting(block.content, isDark = isDarkBg, linkColor = primaryColor)
                                            }
                                            Text(
                                                text = annotated,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = if (isDarkBg) Color.White else MaterialTheme.colorScheme.onSurface
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is DividerBlock -> {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }

                    is PageBreakBlock -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Text(
                                text = "Quebra de Página",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDarkBg) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                            HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }

                    is ImageBlock, is AudioBlock, is CodeBlock, is MathBlock -> {
                        VisualBlockItem(
                            block = block,
                            isDarkBg = isDarkBg,
                            showPlaceholder = false,
                            focusRequester = null,
                            onFocusGained = {},
                            onEnterPressed = {},
                            onBackspaceOnEmpty = {},
                            onToggleFullscreen = {
                                if (depth == 0) {
                                    fullscreenBlockIndex = rootIndex
                                }
                            },
                            onLinkClick = { handleLinkClick(it) },
                            onLongPressChecklist = null,
                            onMoveUp = null,
                            onMoveDown = null,
                            onReplaceMedia = {
                                if (depth == 0) {
                                    pendingReadingMediaReplaceCallback = null
                                    if (block is ImageBlock) {
                                        blockIndexToReplaceForImage = rootIndex
                                        replaceImagePickerLauncher.launch("image/*")
                                    } else if (block is AudioBlock) {
                                        blockIndexToReplaceForAudio = rootIndex
                                        replaceAudioPickerLauncher.launch("audio/*")
                                    }
                                } else {
                                    onRequestCustomReplace { _ ->
                                        if (block is ImageBlock) {
                                            replaceImagePickerLauncher.launch("image/*")
                                        } else if (block is AudioBlock) {
                                            replaceAudioPickerLauncher.launch("audio/*")
                                        }
                                    }
                                }
                            },
                            onUpdate = onUpdateCurrentBlock,
                            onDelete = onDeleteCurrentBlock,
                            isReadOnly = true
                        )
                    }
                }
            }

            // Main Note Content (virtualized LazyColumn for both Edit & Reading modes)
            LazyColumn(
                state = noteLazyListState,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)
                    ),
                contentPadding = PaddingValues(start = 20.dp, end = 28.dp, top = 8.dp, bottom = 24.dp)
            ) {
                if (editorMode != NoteEditorMode.READING) {
                    item(key = "top_reserve", contentType = "spacer") {
                        val topReserveDp = if (topToolbarPrimaryHeightPx > 0) {
                            with(density) { topToolbarPrimaryHeightPx.toDp() } + 2.dp
                        } else {
                            50.dp
                        }
                        Spacer(modifier = Modifier.height(topReserveDp))
                    }
                }

                // 1. Dynamic Meta Strip: Category Pills & Focus Session Chip
                item(key = "meta_strip", contentType = "meta_strip") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        items(categories) { cat ->
                            val isSelected = category == cat.name
                            Surface(
                                shape = CircleShape,
                                color = when {
                                    isSelected && isDarkBg -> primaryColor.copy(alpha = 0.85f)
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                                    isDarkBg -> Color.White.copy(alpha = 0.14f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                                shadowElevation = if (isSelected) 1.dp else 0.dp,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { category = cat.name }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Default.Lightbulb else Icons.Default.Label,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = when {
                                            isDarkBg -> Color.White
                                            isSelected -> primaryColor
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    Text(
                                        text = cat.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = when {
                                            isDarkBg -> Color.White
                                            isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Editorial Timestamp & Reading Pulse
                item(key = "timestamp_row", contentType = "timestamp_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp)
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarToday,
                                contentDescription = null,
                                tint = if (isDarkBg) Color.White else primaryColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = formattedTimestamp,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDarkBg) Color.White.copy(alpha = 0.92f) else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(MaterialTheme.colorScheme.secondary, CircleShape)
                            )
                            Text(
                                text = "$wordCount palavras • $readMinutes min de leitura",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDarkBg) Color.White.copy(alpha = 0.88f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 3. Expressive Cozy Note Title Input
                item(key = "title_input", contentType = "title_input") {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { input ->
                            if (input.contains("\n")) {
                                title = input.replace("\n", "")
                                try { bodyFocusRequester.requestFocus() } catch (_: Exception) {}
                            } else {
                                title = input
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(onNext = {
                            try { bodyFocusRequester.requestFocus() } catch (_: Exception) {}
                        }),
                        placeholder = {
                            Text(
                                "Título acolhedor...",
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = textColor.copy(alpha = 0.4f)
                                )
                            )
                        },
                        textStyle = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            color = textColor
                        ),
                        maxLines = 2,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .testTag("note_full_title_input")
                    )
                }

                // 4. Content Area: Mode Live Preview OR Modo Leitura
                when (editorMode) {
                    NoteEditorMode.LIVE_PREVIEW -> {
                        if (!useVirtualizedEditChunks) {
                            item(key = "live_preview_compact", contentType = "live_preview_compact") {
                                val editorSegments = remember(editorValue.text, sortedMediaTokens) {
                                    buildSegments(editorValue.text, sortedMediaTokens)
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    editorSegments.forEachIndexed { segIdx, seg ->
                                        val rawStart = seg.start.coerceIn(0, editorValue.text.length)
                                        val rawEnd = seg.end.coerceIn(rawStart, editorValue.text.length)
                                        var dispStart = rawStart
                                        var dispEnd = rawEnd
                                        if (segIdx > 0 && dispStart < dispEnd && editorValue.text[dispStart] == '\n') {
                                            dispStart++
                                        }
                                        if (segIdx < editorSegments.lastIndex && dispEnd > dispStart && editorValue.text[dispEnd - 1] == '\n') {
                                            dispEnd--
                                        }
                                        if (dispStart > dispEnd) dispStart = dispEnd

                                        val cursorInsideSeg = editorValue.selection.start in rawStart..rawEnd &&
                                            editorValue.selection.end in rawStart..rawEnd
                                        val shouldRenderField = (dispEnd > dispStart) ||
                                            (segIdx == editorSegments.lastIndex) ||
                                            cursorInsideSeg

                                        if (shouldRenderField) {
                                            ObsidianLivePreviewChunkField(
                                                chunkKey = segIdx,
                                                fullText = editorValue.text,
                                                selection = editorValue.selection,
                                                dispStart = dispStart,
                                                dispEnd = dispEnd,
                                                rawStart = rawStart,
                                                rawEnd = rawEnd,
                                                isFirstSegment = segIdx == 0,
                                                isLastSegment = segIdx == editorSegments.lastIndex,
                                                isSplitContinuation = false,
                                                hasMediaTokens = sortedMediaTokens.isNotEmpty(),
                                                isHistoryApplying = isHistoryApplying,
                                                onConsumeHistoryApplying = { isHistoryApplying = false },
                                                primaryColor = primaryColor,
                                                textColor = textColor,
                                                isDarkBg = isDarkBg,
                                                bodyFocusRequester = bodyFocusRequester,
                                                onRestoreFromIme = { restored -> editorValue = restored },
                                                onCommitEdit = { curText, newVal -> commitLivePreviewEdit(curText, newVal) },
                                                onDeleteLeadingSplitChar = { offset -> deleteLeadingSplitChar(offset) }
                                            )
                                        }

                                        if (segIdx < sortedMediaTokens.size) {
                                            val token = sortedMediaTokens[segIdx]
                                            if (token.isAudio) {
                                                ObsidianWhatsAppAudioPlayer(
                                                    token = token,
                                                    onUpdateTitle = { newTitle ->
                                                        pushHistory()
                                                        val newToken = ObsidianMarkdownEngine.buildUpdatedAudioToken(token, newTitle = newTitle)
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, newToken)
                                                        editorValue = editorValue.copy(text = newText)
                                                    },
                                                    onReplace = {
                                                        tokenToReplaceForAudio = token
                                                        replaceAudioPickerLauncher.launch("audio/*")
                                                    },
                                                    onDelete = {
                                                        pushHistory()
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, "")
                                                            .replace("\n\n\n", "\n\n")
                                                        editorValue = editorValue.copy(text = newText)
                                                    }
                                                )
                                            } else {
                                                ObsidianSideBySideImageWidget(
                                                    token = token,
                                                    isDarkBg = isDarkBg,
                                                    onClickFullscreen = { fullscreenImageUrl = token.url },
                                                    onUpdateAlt = { newAlt ->
                                                        pushHistory()
                                                        val newToken = ObsidianMarkdownEngine.buildUpdatedImageToken(token, newAlt = newAlt)
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, newToken)
                                                        editorValue = editorValue.copy(text = newText)
                                                    },
                                                    onReplace = {
                                                        tokenToReplaceForImage = token
                                                        replaceImagePickerLauncher.launch("image/*")
                                                    },
                                                    onChangeWidth = { newWidth ->
                                                        pushHistory()
                                                        val newToken = ObsidianMarkdownEngine.buildUpdatedImageToken(token, newWidth = newWidth)
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, newToken)
                                                        editorValue = editorValue.copy(text = newText)
                                                    },
                                                    onChangeAlign = { newAlign ->
                                                        pushHistory()
                                                        val newToken = ObsidianMarkdownEngine.buildUpdatedImageToken(token, newAlign = newAlign)
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, newToken)
                                                        editorValue = editorValue.copy(text = newText)
                                                    },
                                                    onChangeSideText = { newSideText ->
                                                        pushHistory()
                                                        val newToken = ObsidianMarkdownEngine.buildUpdatedImageToken(token, newSideText = newSideText)
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, newToken)
                                                        editorValue = editorValue.copy(text = newText)
                                                    },
                                                    onDelete = {
                                                        pushHistory()
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, "")
                                                            .replace("\n\n\n", "\n\n")
                                                        editorValue = editorValue.copy(text = newText)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = editFlowItems,
                                key = { _, flowItem -> flowItem.stableKey },
                                contentType = { _, flowItem ->
                                    when (flowItem) {
                                        is LivePreviewFlowItem.TextChunkItem -> "text_chunk"
                                        is LivePreviewFlowItem.MediaItem -> if (flowItem.token.isAudio) "audio_widget" else "image_widget"
                                    }
                                }
                            ) { flowIdx, flowItem ->
                                when (flowItem) {
                                    is LivePreviewFlowItem.TextChunkItem -> {
                                        val chunk = flowItem.chunk
                                        ObsidianLivePreviewChunkField(
                                            chunkKey = chunk.id,
                                            fullText = editorValue.text,
                                            selection = editorValue.selection,
                                            dispStart = chunk.start,
                                            dispEnd = chunk.end,
                                            rawStart = chunk.rawStart,
                                            rawEnd = chunk.rawEnd,
                                            isFirstSegment = flowIdx == 0 && !chunk.isSplitContinuation,
                                            isLastSegment = chunk.isFinalSegment,
                                            isSplitContinuation = chunk.isSplitContinuation,
                                            hasMediaTokens = sortedMediaTokens.isNotEmpty(),
                                            isHistoryApplying = isHistoryApplying,
                                            onConsumeHistoryApplying = { isHistoryApplying = false },
                                            primaryColor = primaryColor,
                                            textColor = textColor,
                                            isDarkBg = isDarkBg,
                                            bodyFocusRequester = bodyFocusRequester,
                                            onRestoreFromIme = { restored -> editorValue = restored },
                                            onCommitEdit = { curText, newVal -> commitLivePreviewEdit(curText, newVal) },
                                            onDeleteLeadingSplitChar = { offset -> deleteLeadingSplitChar(offset) }
                                        )
                                    }
                                    is LivePreviewFlowItem.MediaItem -> {
                                        val token = flowItem.token
                                        Box(modifier = Modifier.padding(vertical = 8.dp)) {
                                            if (token.isAudio) {
                                                ObsidianWhatsAppAudioPlayer(
                                                    token = token,
                                                    onUpdateTitle = { newTitle ->
                                                        pushHistory()
                                                        val newToken = ObsidianMarkdownEngine.buildUpdatedAudioToken(token, newTitle = newTitle)
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, newToken)
                                                        editorValue = editorValue.copy(text = newText)
                                                    },
                                                    onReplace = {
                                                        tokenToReplaceForAudio = token
                                                        replaceAudioPickerLauncher.launch("audio/*")
                                                    },
                                                    onDelete = {
                                                        pushHistory()
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, "")
                                                            .replace("\n\n\n", "\n\n")
                                                        editorValue = editorValue.copy(text = newText)
                                                    }
                                                )
                                            } else {
                                                ObsidianSideBySideImageWidget(
                                                    token = token,
                                                    isDarkBg = isDarkBg,
                                                    onClickFullscreen = { fullscreenImageUrl = token.url },
                                                    onUpdateAlt = { newAlt ->
                                                        pushHistory()
                                                        val newToken = ObsidianMarkdownEngine.buildUpdatedImageToken(token, newAlt = newAlt)
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, newToken)
                                                        editorValue = editorValue.copy(text = newText)
                                                    },
                                                    onReplace = {
                                                        tokenToReplaceForImage = token
                                                        replaceImagePickerLauncher.launch("image/*")
                                                    },
                                                    onChangeWidth = { newWidth ->
                                                        pushHistory()
                                                        val newToken = ObsidianMarkdownEngine.buildUpdatedImageToken(token, newWidth = newWidth)
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, newToken)
                                                        editorValue = editorValue.copy(text = newText)
                                                    },
                                                    onChangeAlign = { newAlign ->
                                                        pushHistory()
                                                        val newToken = ObsidianMarkdownEngine.buildUpdatedImageToken(token, newAlign = newAlign)
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, newToken)
                                                        editorValue = editorValue.copy(text = newText)
                                                    },
                                                    onChangeSideText = { newSideText ->
                                                        pushHistory()
                                                        val newToken = ObsidianMarkdownEngine.buildUpdatedImageToken(token, newSideText = newSideText)
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, newToken)
                                                        editorValue = editorValue.copy(text = newText)
                                                    },
                                                    onDelete = {
                                                        pushHistory()
                                                        val newText = ObsidianMarkdownEngine.replaceMediaTokenAt(editorValue.text, token, "")
                                                            .replace("\n\n\n", "\n\n")
                                                        editorValue = editorValue.copy(text = newText)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    NoteEditorMode.READING -> {
                        if (isParsingReadingBlocks && readingBlocks.isEmpty() && editorValue.text.isNotBlank()) {
                            item(key = "reading_loading", contentType = "loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(28.dp),
                                        color = primaryColor,
                                        strokeWidth = 2.5.dp
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = readingBlocks,
                                key = { idx, block -> "rb_${idx}_${block::class.simpleName}" },
                                contentType = { _, block -> block::class.simpleName ?: "block" }
                            ) { idx, block ->
                                val isSelectableTextBlock = block !is ImageBlock &&
                                    block !is AudioBlock &&
                                    block !is TableBlock &&
                                    block !is CodeBlock &&
                                    block !is MathBlock &&
                                    block !is DividerBlock &&
                                    block !is PageBreakBlock
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    if (isSelectableTextBlock) {
                                        SelectionContainer {
                                            RenderReadingBlock(
                                                block = block,
                                                rootIndex = idx,
                                                depth = 0,
                                                onUpdateCurrentBlock = { updated ->
                                                    val list = readingBlocks.toMutableList().apply { set(idx, updated) }
                                                    updateBlocksAndMarkdown(list)
                                                },
                                                onDeleteCurrentBlock = {
                                                    val list = readingBlocks.toMutableList().apply { removeAt(idx) }
                                                    updateBlocksAndMarkdown(list)
                                                },
                                                onRequestCustomReplace = {}
                                            )
                                        }
                                    } else {
                                        RenderReadingBlock(
                                            block = block,
                                            rootIndex = idx,
                                            depth = 0,
                                            onUpdateCurrentBlock = { updated ->
                                                val list = readingBlocks.toMutableList().apply { set(idx, updated) }
                                                updateBlocksAndMarkdown(list)
                                            },
                                            onDeleteCurrentBlock = {
                                                val list = readingBlocks.toMutableList().apply { removeAt(idx) }
                                                updateBlocksAndMarkdown(list)
                                            },
                                            onRequestCustomReplace = {}
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Pequena margem final para rolagem confortável sem espaço excessivo
                item(key = "bottom_spacer", contentType = "spacer") {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                    )
                }
            }

            // Formatting Toolbar Helpers (strictly locked to TOP or BOTTOM — no free dragging)
            val firstModuleTools = remember(toolbarItemsOrder) { toolbarItemsOrder.take(13) }
            val secondModuleTools = remember(toolbarItemsOrder) { toolbarItemsOrder.drop(13) }

            @Composable
            fun RenderToolbarToolItem(toolId: String) {
                when (toolId) {
                    "bold" -> ToolbarToolButton(label = "B", icon = Icons.Default.FormatBold) {
                        pushHistory()
                        editorValue = ObsidianMarkdownEngine.wrapSelection(editorValue, "**", "**")
                    }
                    "italic" -> ToolbarToolButton(label = "I", icon = Icons.Default.FormatItalic) {
                        pushHistory()
                        editorValue = ObsidianMarkdownEngine.wrapSelection(editorValue, "*", "*")
                    }
                    "inline_code" -> ToolbarToolButton(label = "<>", icon = Icons.Default.Code) {
                        if (editorMode == NoteEditorMode.READING) {
                            Toast.makeText(context, "Mude para o modo de Edição para formatar texto", Toast.LENGTH_SHORT).show()
                        } else {
                            pushHistory()
                            editorValue = ObsidianMarkdownEngine.wrapSelection(editorValue, "`", "`")
                        }
                    }
                    "titles" -> Box {
                        ToolbarToolButton(label = "Título", icon = Icons.Default.Title) {
                            showTitlesMenu = true
                        }
                        DropdownMenu(
                            expanded = showTitlesMenu,
                            onDismissRequest = { showTitlesMenu = false },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            DropdownMenuItem(
                                text = { Text("H1 - Título Principal", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                                onClick = {
                                    showTitlesMenu = false
                                    pushHistory()
                                    editorValue = ObsidianMarkdownEngine.toggleLinePrefix(editorValue, "# ")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("H2 - Subtítulo", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                                onClick = {
                                    showTitlesMenu = false
                                    pushHistory()
                                    editorValue = ObsidianMarkdownEngine.toggleLinePrefix(editorValue, "## ")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("H3 - Seção", fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                                onClick = {
                                    showTitlesMenu = false
                                    pushHistory()
                                    editorValue = ObsidianMarkdownEngine.toggleLinePrefix(editorValue, "### ")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("H4 - Subseção", fontSize = 13.sp) },
                                onClick = {
                                    showTitlesMenu = false
                                    pushHistory()
                                    editorValue = ObsidianMarkdownEngine.toggleLinePrefix(editorValue, "#### ")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("H5 - Tópico", fontSize = 12.sp) },
                                onClick = {
                                    showTitlesMenu = false
                                    pushHistory()
                                    editorValue = ObsidianMarkdownEngine.toggleLinePrefix(editorValue, "##### ")
                                }
                            )
                        }
                    }
                    "checklist" -> ToolbarToolButton(label = "Checklist", icon = Icons.Default.CheckBox) {
                        pushHistory()
                        editorValue = ObsidianMarkdownEngine.toggleLinePrefix(editorValue, "- [ ] ")
                    }
                    "to_task" -> ToolbarToolButton(label = "Para Tarefa", icon = Icons.Default.AddTask) {
                        val lines = editorValue.text.lines()
                        val checklistLine = lines.firstOrNull { it.trim().startsWith("- [ ]") || it.trim().startsWith("* [ ]") }
                            ?: lines.firstOrNull { it.trim().startsWith("- [x]") || it.trim().startsWith("* [x]") }
                        val extracted = if (checklistLine != null) {
                            checklistLine.trim().substring(5).removePrefix("~~").removeSuffix("~~").trim()
                        } else {
                            editorValue.text.take(60).trim().ifBlank { title.ifBlank { "Minha Tarefa" } }
                        }
                        checklistItemToConvert = extracted
                    }
                    "list" -> Box {
                        ToolbarToolButton(label = "Lista", icon = Icons.AutoMirrored.Filled.FormatListBulleted) {
                            showListStyleMenu = true
                        }
                        DropdownMenu(
                            expanded = showListStyleMenu,
                            onDismissRequest = { showListStyleMenu = false },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            DropdownMenuItem(
                                text = { Text("• Lista com pontos") },
                                onClick = {
                                    showListStyleMenu = false
                                    pushHistory()
                                    editorValue = ObsidianMarkdownEngine.toggleListStyle(editorValue, ListStyleType.BULLET)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("1, 2, 3 — Lista numérica") },
                                onClick = {
                                    showListStyleMenu = false
                                    pushHistory()
                                    editorValue = ObsidianMarkdownEngine.toggleListStyle(editorValue, ListStyleType.ARABIC)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("I, II, III — Lista romana") },
                                onClick = {
                                    showListStyleMenu = false
                                    pushHistory()
                                    editorValue = ObsidianMarkdownEngine.toggleListStyle(editorValue, ListStyleType.ROMAN)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("a), b), c) — Lista alfabética") },
                                onClick = {
                                    showListStyleMenu = false
                                    pushHistory()
                                    editorValue = ObsidianMarkdownEngine.toggleListStyle(editorValue, ListStyleType.ALPHA)
                                }
                            )
                        }
                    }
                    "quote" -> ToolbarToolButton(label = "Citação", icon = Icons.Default.FormatQuote) {
                        pushHistory()
                        editorValue = ObsidianMarkdownEngine.toggleLinePrefix(editorValue, "> ")
                    }
                    "table" -> ToolbarToolButton(label = "Tabela", icon = Icons.Default.TableChart) {
                        if (editorMode == NoteEditorMode.READING) {
                            val defaultTable = "| Coluna 1 | Coluna 2 |\n| --- | --- |\n|  |  |"
                            appendToEndOfNote(defaultTable)
                        } else {
                            showCreateTableDialog = true
                        }
                    }
                    "code_block" -> ToolbarToolButton(label = "Código", icon = Icons.Default.Code) {
                        if (editorMode == NoteEditorMode.READING) {
                            Toast.makeText(context, "Mude para o modo de Edição para inserir código", Toast.LENGTH_SHORT).show()
                        } else {
                            pushHistory()
                            editorValue = ObsidianMarkdownEngine.wrapOrInsertBlock(
                                editorValue,
                                "```kotlin\n",
                                "\n```",
                                "```kotlin\n// código\n```"
                            )
                        }
                    }
                    "math" -> ToolbarToolButton(label = "Math", icon = Icons.Default.Functions) {
                        if (editorMode == NoteEditorMode.READING) {
                            Toast.makeText(context, "Mude para o modo de Edição para inserir matemática", Toast.LENGTH_SHORT).show()
                        } else {
                            pushHistory()
                            editorValue = ObsidianMarkdownEngine.wrapOrInsertBlock(
                                editorValue,
                                "$$\n",
                                "\n$$",
                                "$$ E = mc^2 $$"
                            )
                        }
                    }
                    "divider" -> ToolbarToolButton(label = "Divisor", icon = Icons.Default.HorizontalRule) {
                        pushHistory()
                        editorValue = ObsidianMarkdownEngine.insertMediaToken(editorValue, "---")
                    }
                    "image" -> ToolbarToolButton(label = "Imagem", icon = Icons.Default.Image) {
                        imagePickerLauncher.launch("image/*")
                    }
                    "audio" -> ToolbarToolButton(label = "Áudio", icon = Icons.Default.Audiotrack) {
                        audioPickerLauncher.launch("audio/*")
                    }
                    "record" -> ToolbarToolButton(
                        label = if (isRecordingAudio) "Parar" else "Gravar",
                        icon = if (isRecordingAudio) Icons.Default.Stop else Icons.Default.Mic
                    ) {
                        if (isRecordingAudio) {
                            stopRecording()
                        } else {
                            recordAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    "strikethrough" -> ToolbarToolButton(label = "Tachado", icon = Icons.Default.FormatStrikethrough) {
                        pushHistory()
                        editorValue = ObsidianMarkdownEngine.wrapSelection(editorValue, "~~", "~~")
                    }
                    "underline" -> ToolbarToolButton(label = "Sublinhado", icon = Icons.Default.FormatUnderlined) {
                        pushHistory()
                        editorValue = ObsidianMarkdownEngine.wrapSelection(editorValue, "<u>", "</u>")
                    }
                    "highlight" -> ToolbarToolButton(label = "Destaque", icon = Icons.Default.BorderColor) {
                        pushHistory()
                        editorValue = ObsidianMarkdownEngine.wrapSelection(editorValue, "==", "==")
                    }
                    "callout" -> Box {
                        ToolbarToolButton(label = "Callout", icon = Icons.Default.Announcement) {
                            showCalloutMenu = true
                        }
                        DropdownMenu(
                            expanded = showCalloutMenu,
                            onDismissRequest = { showCalloutMenu = false },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            DropdownMenuItem(text = { Text("ℹ️ Info") }, onClick = { showCalloutMenu = false; pushHistory(); editorValue = ObsidianMarkdownEngine.wrapSelectionInCallout(editorValue, "INFO", "Informação...") })
                            DropdownMenuItem(text = { Text("💡 Dica") }, onClick = { showCalloutMenu = false; pushHistory(); editorValue = ObsidianMarkdownEngine.wrapSelectionInCallout(editorValue, "TIP", "Dica importante...") })
                            DropdownMenuItem(text = { Text("⚠️ Aviso") }, onClick = { showCalloutMenu = false; pushHistory(); editorValue = ObsidianMarkdownEngine.wrapSelectionInCallout(editorValue, "WARNING", "Atenção...") })
                            DropdownMenuItem(text = { Text("🚨 Importante") }, onClick = { showCalloutMenu = false; pushHistory(); editorValue = ObsidianMarkdownEngine.wrapSelectionInCallout(editorValue, "IMPORTANT", "Crítico...") })
                        }
                    }
                    "details" -> ToolbarToolButton(label = "Recolhível", icon = Icons.Default.UnfoldMore) {
                        pushHistory()
                        editorValue = ObsidianMarkdownEngine.wrapOrInsertBlock(
                            editorValue,
                            "<details><summary>Resumo</summary>\n\n",
                            "\n\n</details>",
                            "<details><summary>Resumo</summary>\nConteúdo recolhível\n</details>"
                        )
                    }
                    "pagebreak" -> ToolbarToolButton(label = "Quebra de página", icon = Icons.Default.HorizontalSplit) {
                        pushHistory()
                        editorValue = ObsidianMarkdownEngine.insertTextAtCursor(editorValue, "\n\n<!-- pagebreak -->\n\n")
                        Toast.makeText(context, "Quebra de página inserida", Toast.LENGTH_SHORT).show()
                    }
                    "find_replace" -> ToolbarToolButton(label = "Buscar/Substituir", icon = Icons.Default.FindReplace) {
                        showFindReplaceDialog = true
                    }
                    "link_entity" -> ToolbarToolButton(label = "Vincular", icon = Icons.Default.Share) {
                        showLinkToEntityDialog = true
                    }
                    "pagination" -> Box {
                        ToolbarToolButton(
                            label = when (notePaginationType) {
                                NotePaginationType.NONE -> "Paginação"
                                NotePaginationType.ARABIC -> "Pág: 1."
                                NotePaginationType.ROMAN -> "Pág: I."
                            },
                            icon = Icons.Default.FormatListNumbered
                        ) {
                            showPaginationMenu = true
                        }
                        DropdownMenu(
                            expanded = showPaginationMenu,
                            onDismissRequest = { showPaginationMenu = false },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            DropdownMenuItem(
                                text = { Text("Nenhuma (Sem numeração)") },
                                leadingIcon = {
                                    if (notePaginationType == NotePaginationType.NONE) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = primaryColor)
                                    }
                                },
                                onClick = {
                                    notePaginationType = NotePaginationType.NONE
                                    showPaginationMenu = false
                                    Toast.makeText(context, "Paginação desativada", Toast.LENGTH_SHORT).show()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Numeração Arábica (1., 2., 3...)") },
                                leadingIcon = {
                                    if (notePaginationType == NotePaginationType.ARABIC) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = primaryColor)
                                    }
                                },
                                onClick = {
                                    notePaginationType = NotePaginationType.ARABIC
                                    showPaginationMenu = false
                                    Toast.makeText(context, "Paginação Arábica (1.) ativada para exportações", Toast.LENGTH_SHORT).show()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Numeração Romana (I., II., III...)") },
                                leadingIcon = {
                                    if (notePaginationType == NotePaginationType.ROMAN) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = primaryColor)
                                    }
                                },
                                onClick = {
                                    notePaginationType = NotePaginationType.ROMAN
                                    showPaginationMenu = false
                                    Toast.makeText(context, "Paginação Romana (I.) ativada para exportações", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                    "toc" -> ToolbarToolButton(label = "Índice", icon = Icons.AutoMirrored.Filled.Toc) {
                        pushHistory()
                        val generated = NoteExportHelper.generateTableOfContents(editorValue.text)
                        if (generated == editorValue.text) {
                            Toast.makeText(context, "Nenhum título (#) encontrado para gerar o índice.", Toast.LENGTH_SHORT).show()
                        } else {
                            editorValue = TextFieldValue(text = generated, selection = TextRange(0))
                            Toast.makeText(context, "Índice gerado no início com quebra de página!", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            @Composable
            fun FormattingToolbarCard() {
                val toolbarShape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)

                Surface(
                    shape = toolbarShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), toolbarShape)
                ) {
                    if (isToolbarMinimized) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged {
                                    topToolbarPrimaryHeightPx = it.height
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Barra de ferramentas",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color.White else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { isToolbarMinimized = false }
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = { isToolbarMinimized = false },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Expandir menu",
                                    tint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            @Composable
                            fun SecondaryModuleRow() {
                                AnimatedVisibility(visible = showAdvancedToolbar) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        tonalElevation = 4.dp,
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .horizontalScroll(rememberScrollState())
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            for (toolId in secondModuleTools) {
                                                RenderToolbarToolItem(toolId)
                                            }
                                        }
                                    }
                                }
                            }

                            @Composable
                            fun PrimaryModuleRow() {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onSizeChanged {
                                            topToolbarPrimaryHeightPx = it.height
                                        }
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    // Minimize toggle
                                    IconButton(
                                        onClick = { isToolbarMinimized = true },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowUp,
                                            contentDescription = "Minimizar",
                                            modifier = Modifier.size(16.dp),
                                            tint = if (isDark) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    VerticalDivider(
                                        modifier = Modifier
                                            .height(20.dp)
                                            .padding(horizontal = 2.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )

                                    for (toolId in firstModuleTools) {
                                        RenderToolbarToolItem(toolId)
                                    }

                                    VerticalDivider(
                                        modifier = Modifier
                                            .height(20.dp)
                                            .padding(horizontal = 4.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )

                                    // Expand / collapse 2º módulo
                                    IconButton(
                                        onClick = { showAdvancedToolbar = !showAdvancedToolbar },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .background(
                                                if (showAdvancedToolbar) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                                CircleShape
                                            )
                                    ) {
                                        Icon(
                                            imageVector = if (showAdvancedToolbar) {
                                                Icons.Default.KeyboardArrowUp
                                            } else {
                                                Icons.Default.Tune
                                            },
                                            contentDescription = if (showAdvancedToolbar) "Recolher 2º módulo" else "Exibir 2º módulo",
                                            tint = when {
                                                isDark -> Color.White
                                                showAdvancedToolbar -> primaryColor
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            PrimaryModuleRow()
                            SecondaryModuleRow()
                        }
                    }
                }
            }

            // Menu de formatação fixado na parte superior acima das categorias — some ao rolar para baixo e volta ao rolar para cima
            AnimatedVisibility(
                visible = editorMode != NoteEditorMode.READING && isTopToolbarVisible,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .zIndex(10f)
                    .testTag("note_toolbar_top_container")
            ) {
                FormattingToolbarCard()
            }

            // Right-edge quick-navigation rail for Notes (Edit & Reading modes)
            val railTopReserveDp = if (editorMode != NoteEditorMode.READING && isTopToolbarVisible) {
                if (topToolbarPrimaryHeightPx > 0) with(density) { topToolbarPrimaryHeightPx.toDp() } + 10.dp else 60.dp
            } else {
                12.dp
            }
            NoteQuickNavRailOverlay(
                listState = noteLazyListState,
                totalItems = totalLazyItems,
                headings = noteHeadings,
                isEditMode = editorMode != NoteEditorMode.READING,
                railTopReserveDp = railTopReserveDp,
                onScrubToFraction = { frac ->
                    coroutineScope.launch {
                        scrubLazyListToFraction(noteLazyListState, totalLazyItems, frac)
                    }
                },
                onSelectHeading = { heading ->
                    coroutineScope.launch {
                        val safeIdx = heading.pageIndex.coerceIn(0, (totalLazyItems - 1).coerceAtLeast(0))
                        if (editorMode == NoteEditorMode.LIVE_PREVIEW && !useVirtualizedEditChunks) {
                            val itemSize = noteLazyListState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.index == safeIdx }?.size ?: 0
                            val totalLen = editorValue.text.length.coerceAtLeast(1)
                            val approxPx = if (itemSize > 0) {
                                ((heading.charOffset.toFloat() / totalLen.toFloat()) * itemSize).roundToInt()
                                    .coerceIn(0, (itemSize - 1).coerceAtLeast(0))
                            } else {
                                0
                            }
                            noteLazyListState.animateScrollToItem(safeIdx, approxPx)
                        } else {
                            val scrollOffset = if (editorMode != NoteEditorMode.READING && isTopToolbarVisible && safeIdx > contentStartIndex) {
                                -topClearancePx.roundToInt()
                            } else {
                                0
                            }
                            noteLazyListState.animateScrollToItem(safeIdx, scrollOffset)
                        }
                    }
                }
            )

            // CitraRecord recording HUD
            if (isRecordingAudio) {
                val recordHudBottomPadding = 20.dp
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(
                            WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)
                        )
                        .padding(bottom = recordHudBottomPadding)
                        .zIndex(12f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(Color.Red, CircleShape)
                        )
                        val minutes = recordingSeconds / 60
                        val seconds = recordingSeconds % 60
                        Text(
                            text = String.format("%02d:%02d", minutes, seconds),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "Gravando em CitraRecord...",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Button(
                            onClick = { stopRecording() },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Concluir", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Bottom-center pop-up feedback when saving note (removed per user request)
            androidx.compose.animation.AnimatedVisibility(
                visible = false,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding()
                    .padding(bottom = 76.dp)
                    .zIndex(100f)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Nota salva",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    // Full screen Code or Math editor dialog with Undo, Redo, Copy, and Paste
    if (fullscreenBlockIndex != null) {
        val currentBlocks = SmoothMarkdownConverter.markdownToBlocks(editorValue.text)
        if (fullscreenBlockIndex!! in currentBlocks.indices) {
            val targetBlock = currentBlocks[fullscreenBlockIndex!!]
            FullScreenBlockDialog(
                block = targetBlock,
                onDismiss = { fullscreenBlockIndex = null },
                onUpdate = { updated ->
                    pushHistory()
                    val newBlocks = currentBlocks.toMutableList().apply { set(fullscreenBlockIndex!!, updated) }
                    val md = SmoothMarkdownConverter.blocksToMarkdown(newBlocks)
                    editorValue = editorValue.copy(text = md)
                }
            )
        }
    }

    // Full screen image preview, rotate & crop dialog
    if (fullscreenImageUrl != null) {
        val currentImg = fullscreenImageUrl!!
        ImageFullScreenCropRotateDialog(
            imageUrl = currentImg,
            onDismiss = { fullscreenImageUrl = null },
            onSaveImage = { newSavedPath ->
                pushHistory()
                val oldText = editorValue.text
                val updatedText = if (oldText.contains(currentImg)) {
                    oldText.replace(currentImg, newSavedPath)
                } else {
                    oldText
                }
                editorValue = editorValue.copy(text = updatedText)
                fullscreenImageUrl = null
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Imagem cortada/rotacionada e guardada com sucesso!")
                }
            }
        )
    }

    // Modal para criar tabela no estilo Excel (escolher linhas e colunas)
    if (showCreateTableDialog) {
        CreateTableDialog(
            onDismiss = { showCreateTableDialog = false },
            onConfirm = { rows, cols ->
                showCreateTableDialog = false
                pushHistory()
                val safeCols = cols.coerceIn(1, 20)
                val safeRows = rows.coerceIn(1, 50)
                val header = (1..safeCols).joinToString(" | ", prefix = "| ", postfix = " |") { "Coluna $it" }
                val separator = (1..safeCols).joinToString(" | ", prefix = "| ", postfix = " |") { "---" }
                val bodyLines = (1..safeRows).map { r ->
                    (1..safeCols).joinToString(" | ", prefix = "| ", postfix = " |") { "" }
                }
                val tableMarkdown = (listOf(header, separator) + bodyLines).joinToString("\n") + "\n"
                if (editorMode == NoteEditorMode.READING) {
                    appendToEndOfNote(tableMarkdown)
                } else {
                    editorValue = ObsidianMarkdownEngine.insertMediaToken(editorValue, tableMarkdown)
                }
            }
        )
    }

    // Audio Export Warning Modal per user requirement
    if (showAudioExportWarningDialog) {
        AlertDialog(
            onDismissRequest = { showAudioExportWarningDialog = false },
            icon = { Text("🎵", fontSize = 28.sp) },
            title = { Text("Exportação com Áudio", fontWeight = FontWeight.Bold) },
            text = {
                Text("O arquivo ficará bem maior por causa do áudio")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAudioExportWarningDialog = false
                        val blocks = SmoothMarkdownConverter.markdownToBlocks(editorValue.text)
                        val uri = NoteExportHelper.exportToHtmlFile(context, title, category, blocks, primaryColor.toArgb())
                        NoteExportHelper.shareUri(context, uri, "text/html", "Exportar Página Web (.html)")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Text("Continuar", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAudioExportWarningDialog = false }
                ) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Link insertion/editing modal
    if (showLinkDialog) {
        LinkEditorDialog(
            allNotes = allNotes,
            onDismiss = { showLinkDialog = false },
            onConfirm = { target, label ->
                showLinkDialog = false
                pushHistory()
                val linkToken = if (label.isNotBlank()) "[$label]($target)" else "[$target]($target)"
                editorValue = ObsidianMarkdownEngine.insertMediaToken(editorValue, linkToken)
            }
        )
    }

    // Find and Replace modal
    if (showFindReplaceDialog) {
        FindReplaceDialog(
            documentText = editorValue.text,
            onDismiss = { showFindReplaceDialog = false },
            onNavigateToMatch = { start, end ->
                if (editorMode == NoteEditorMode.READING) {
                    switchEditorMode(NoteEditorMode.LIVE_PREVIEW)
                }
                val safeStart = start.coerceIn(0, editorValue.text.length)
                val safeEnd = end.coerceIn(safeStart, editorValue.text.length)
                editorValue = editorValue.copy(selection = TextRange(safeStart, safeEnd))
                val totalLen = editorValue.text.length.coerceAtLeast(1)
                val ratio = safeStart.toFloat() / totalLen.toFloat()
                coroutineScope.launch {
                    kotlinx.coroutines.delay(60)
                    val totalItems = noteLazyListState.layoutInfo.totalItemsCount.coerceAtLeast(1)
                    if (useVirtualizedEditChunks && editFlowItems.isNotEmpty()) {
                        val flowIdx = editFlowItems.indexOfFirst { item ->
                            item is LivePreviewFlowItem.TextChunkItem && safeStart in item.chunk.start..item.chunk.end
                        }.let { found ->
                            if (found >= 0) found
                            else editFlowItems.indexOfFirst { item ->
                                item is LivePreviewFlowItem.TextChunkItem && safeStart <= item.chunk.end
                            }.coerceAtLeast(0)
                        }
                        val targetIdx = (contentStartIndex + flowIdx).coerceIn(0, totalItems - 1)
                        noteLazyListState.animateScrollToItem(targetIdx)
                    } else {
                        scrubLazyListToFraction(noteLazyListState, totalItems, ratio)
                    }
                }
            },
            onReplaceSingle = { start, end, replaceWith ->
                if (start in 0..editorValue.text.length && end in start..editorValue.text.length) {
                    pushHistory()
                    val updated = editorValue.text.substring(0, start) + replaceWith + editorValue.text.substring(end)
                    val newCursor = (start + replaceWith.length).coerceIn(0, updated.length)
                    editorValue = editorValue.copy(text = updated, selection = TextRange(newCursor, newCursor))
                }
            },
            onReplaceAll = { find, replaceWith, matchCase ->
                if (find.isNotEmpty()) {
                    pushHistory()
                    val updated = editorValue.text.replace(find, replaceWith, ignoreCase = !matchCase)
                    editorValue = editorValue.copy(text = updated)
                }
            }
        )
    }

    // Convert Checklist to Task modal (Direct Task Creation using identical task creation form)
    if (checklistItemToConvert != null) {
        QuickAddTaskDialog(
            categories = categories,
            initialTitle = checklistItemToConvert!!,
            onDismiss = { checklistItemToConvert = null },
            onConfirm = { taskTitle, taskCategory, taskPriority, dueDateText, dueTimestamp, reminderMinutesBefore ->
                checklistItemToConvert = null
                if (onConvertChecklistToDirectTask != null) {
                    onConvertChecklistToDirectTask(taskTitle, taskCategory, taskPriority.name, dueDateText, dueTimestamp, reminderMinutesBefore)
                } else {
                    onConvertChecklistToTask?.invoke(taskTitle, dueDateText)
                }
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Tarefa criada com sucesso: $taskTitle ($dueDateText)")
                }
            }
        )
    }

    // Link note to Task, Habit, or Focus Session
    if (showLinkToEntityDialog) {
        LinkNoteToEntityDialog(
            tasks = tasks,
            habits = habits,
            onDismiss = { showLinkToEntityDialog = false },
            onSelectEntity = { description ->
                showLinkToEntityDialog = false
                pushHistory()
                val calloutToken = "> [!INFO] Vinculado a: $description"
                editorValue = ObsidianMarkdownEngine.insertMediaToken(editorValue, calloutToken)
            }
        )
    }

    // Background Image Customization Modal Bottom Sheet
    if (showBgSettingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBgSettingsSheet = false },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Ajustar Imagem de Fundo",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Desfoque", fontSize = 13.sp)
                        Text("${(bgBlur * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = bgBlur,
                        onValueChange = { bgBlur = it },
                        valueRange = 0f..1f
                    )
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Luminosidade & Contraste", fontSize = 13.sp)
                        Text("${(bgBrightness * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = bgBrightness,
                        onValueChange = { bgBrightness = it },
                        valueRange = 0.15f..1f
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Mudar Imagem")
                    }

                    Button(
                        onClick = {
                            bgUri = null
                            processedBackgroundBitmap = null
                            showBgSettingsSheet = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = RedAction),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Remover", color = Color.White)
                    }
                }
            }
        }
    }

    // Dialog for version history (Restore or Create local copy)
    if (showVersionHistoryDialog) {
        VersionHistoryDialog(
            versions = noteVersions,
            onDismiss = { showVersionHistoryDialog = false },
            onRestore = { version ->
                showVersionHistoryDialog = false
                pushHistory()
                title = version.title
                editorValue = TextFieldValue(version.content)
                onRestoreVersion?.invoke(version)
            },
            onCreateLocalCopy = { version ->
                showVersionHistoryDialog = false
                onCreateLocalCopy?.invoke(version)
            }
        )
    }
    } // end MaterialTheme(noteColorScheme)

    // Note Color Picker Dialog rendered outside noteColorScheme so DEFAULT swatch retains true appThemePrimary
    if (showColorPickerDialog) {
        NoteColorPickerDialog(
            currentColorKey = noteColor,
            onDismiss = { showColorPickerDialog = false },
            onSelectColor = { selected ->
                noteColor = selected
            }
        )
    }
}

@Composable
private fun VersionHistoryDialog(
    versions: List<NoteVersion>,
    onDismiss: () -> Unit,
    onRestore: (NoteVersion) -> Unit,
    onCreateLocalCopy: (NoteVersion) -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Histórico de Versões", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            if (versions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Nenhuma versão anterior registrada para esta nota.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(versions.sortedByDescending { it.versionNumber }) { v ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Versão #${v.versionNumber}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = dateFormat.format(Date(v.timestamp)),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "Por: ${v.authorName}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = v.content.take(120).replace("\n", " ") + if (v.content.length > 120) "..." else "",
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = { onCreateLocalCopy(v) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("Criar cópia local", fontSize = 11.sp)
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Button(
                                        onClick = { onRestore(v) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("Restaurar", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        }
    )
}

private const val LARGE_NOTE_PARSE_THRESHOLD = 3_000
private const val VIRTUALIZED_EDIT_TEXT_THRESHOLD = 1_800
private const val VIRTUALIZED_EDIT_MEDIA_THRESHOLD = 4
private const val EDIT_CHUNK_TRIGGER_CHARS = 2_200
private const val EDIT_CHUNK_TARGET_CHARS = 1_500
private const val EDIT_CHUNK_HARD_MAX_CHARS = 4_500

private data class EditorTextSegment(val start: Int, val end: Int)

private data class EditorChunk(
    val id: Long,
    val segmentIndex: Int,
    val start: Int,
    val end: Int,
    val rawStart: Int,
    val rawEnd: Int,
    val isSplitContinuation: Boolean,
    val isFinalSegment: Boolean
)

private sealed interface LivePreviewFlowItem {
    val stableKey: String

    data class TextChunkItem(val chunk: EditorChunk) : LivePreviewFlowItem {
        override val stableKey: String get() = "chunk_${chunk.id}"
    }

    data class MediaItem(val tokenIndex: Int, val token: MediaTokenInfo) : LivePreviewFlowItem {
        override val stableKey: String get() = "media_${tokenIndex}_${token.isAudio}_${token.url.hashCode()}"
    }
}

private fun buildSegments(text: String, sortedMediaTokens: List<MediaTokenInfo>): List<EditorTextSegment> {
    val list = ArrayList<EditorTextSegment>(sortedMediaTokens.size + 1)
    var cursor = 0
    for (tok in sortedMediaTokens) {
        val s = tok.startOffset.coerceIn(cursor, text.length)
        val e = tok.endOffset.coerceIn(s, text.length)
        list.add(EditorTextSegment(cursor, s))
        cursor = e
    }
    list.add(EditorTextSegment(cursor, text.length))
    return list
}

private fun splitSegmentsIntoChunks(
    text: String,
    segments: List<EditorTextSegment>,
    nextChunkId: () -> Long
): List<EditorChunk> {
    val out = ArrayList<EditorChunk>(segments.size * 2)
    for (segIdx in segments.indices) {
        val seg = segments[segIdx]
        val rawStart = seg.start.coerceIn(0, text.length)
        val rawEnd = seg.end.coerceIn(rawStart, text.length)
        var dispStart = rawStart
        var dispEnd = rawEnd
        if (segIdx > 0 && dispStart < dispEnd && text[dispStart] == '\n') {
            dispStart++
        }
        if (segIdx < segments.lastIndex && dispEnd > dispStart && text[dispEnd - 1] == '\n') {
            dispEnd--
        }
        if (dispStart > dispEnd) dispStart = dispEnd

        val isLastSegInDoc = segIdx == segments.lastIndex
        if (dispEnd - dispStart <= EDIT_CHUNK_TRIGGER_CHARS) {
            out.add(
                EditorChunk(
                    id = nextChunkId(),
                    segmentIndex = segIdx,
                    start = dispStart,
                    end = dispEnd,
                    rawStart = rawStart,
                    rawEnd = rawEnd,
                    isSplitContinuation = false,
                    isFinalSegment = isLastSegInDoc
                )
            )
            continue
        }

        var pos = dispStart
        while (pos < dispEnd) {
            val remaining = dispEnd - pos
            val isFirstInSeg = pos == dispStart
            if (remaining <= EDIT_CHUNK_TRIGGER_CHARS) {
                out.add(
                    EditorChunk(
                        id = nextChunkId(),
                        segmentIndex = segIdx,
                        start = pos,
                        end = dispEnd,
                        rawStart = if (isFirstInSeg) rawStart else pos,
                        rawEnd = rawEnd,
                        isSplitContinuation = !isFirstInSeg,
                        isFinalSegment = isLastSegInDoc
                    )
                )
                break
            }

            val preferredSplitMax = minOf(dispEnd - 1, pos + EDIT_CHUNK_TARGET_CHARS)
            var nl = if (preferredSplitMax >= pos + 300) text.lastIndexOf('\n', preferredSplitMax) else -1
            if (nl < pos + 300) {
                val forwardLimit = minOf(dispEnd - 1, pos + EDIT_CHUNK_HARD_MAX_CHARS - 200)
                val nextNl = if (pos + 300 < forwardLimit) text.indexOf('\n', pos + 300) else -1
                nl = if (nextNl in (pos + 1) until forwardLimit) nextNl else -1
            }

            if (nl != -1 && nl < dispEnd - 1) {
                out.add(
                    EditorChunk(
                        id = nextChunkId(),
                        segmentIndex = segIdx,
                        start = pos,
                        end = nl,
                        rawStart = if (isFirstInSeg) rawStart else pos,
                        rawEnd = nl,
                        isSplitContinuation = !isFirstInSeg,
                        isFinalSegment = false
                    )
                )
                pos = nl + 1
            } else {
                val hardEnd = minOf(dispEnd, pos + EDIT_CHUNK_TARGET_CHARS)
                val reachedSegEnd = hardEnd >= dispEnd
                out.add(
                    EditorChunk(
                        id = nextChunkId(),
                        segmentIndex = segIdx,
                        start = pos,
                        end = hardEnd,
                        rawStart = if (isFirstInSeg) rawStart else pos,
                        rawEnd = if (reachedSegEnd) rawEnd else hardEnd,
                        isSplitContinuation = !isFirstInSeg,
                        isFinalSegment = isLastSegInDoc && reachedSegEnd
                    )
                )
                pos = hardEnd
            }
        }
    }
    return out
}

private fun reconcileAnchoredChunks(
    oldText: String,
    oldChunks: List<EditorChunk>,
    oldMediaMatches: List<String>,
    newText: String,
    newTokens: List<MediaTokenInfo>,
    nextChunkId: () -> Long
): Pair<List<EditorChunk>, List<String>> {
    val newMediaMatches = newTokens.map { it.rawMatch }
    val delta = newText.length - oldText.length
    if (oldChunks.isNotEmpty() && oldMediaMatches == newMediaMatches) {
        if (delta == 0 && newText == oldText) {
            return oldChunks to newMediaMatches
        }
        if (kotlin.math.abs(delta) <= 250) {
            val minLen = minOf(oldText.length, newText.length)
            var prefix = 0
            while (prefix < minLen && oldText[prefix] == newText[prefix]) prefix++
            var suffix = 0
            while (suffix < (minLen - prefix) &&
                oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]
            ) {
                suffix++
            }
            val oldEditEnd = oldText.length - suffix

            val targetIdx = oldChunks.indexOfFirst { prefix >= it.start && oldEditEnd <= it.end }
            if (targetIdx != -1) {
                val target = oldChunks[targetIdx]
                val newChunkLen = (target.end + delta) - target.start
                if (newChunkLen <= EDIT_CHUNK_HARD_MAX_CHARS) {
                    val updated = oldChunks.mapIndexed { idx, ch ->
                        when {
                            idx < targetIdx -> ch
                            idx == targetIdx -> ch.copy(
                                end = ch.end + delta,
                                rawEnd = ch.rawEnd + delta
                            )
                            else -> ch.copy(
                                start = ch.start + delta,
                                end = ch.end + delta,
                                rawStart = ch.rawStart + delta,
                                rawEnd = ch.rawEnd + delta
                            )
                        }
                    }
                    return updated to newMediaMatches
                }
            }

            if (delta == -1 && prefix == oldEditEnd - 1) {
                val mergeRightIdx = oldChunks.indexOfFirst {
                    it.isSplitContinuation && it.start == oldEditEnd
                }
                if (mergeRightIdx > 0) {
                    val left = oldChunks[mergeRightIdx - 1]
                    val right = oldChunks[mergeRightIdx]
                    if ((right.end + delta) - left.start <= EDIT_CHUNK_HARD_MAX_CHARS) {
                        val merged = left.copy(
                            end = right.end + delta,
                            rawEnd = right.rawEnd + delta,
                            isFinalSegment = right.isFinalSegment
                        )
                        val updated = ArrayList<EditorChunk>(oldChunks.size - 1)
                        for (idx in oldChunks.indices) {
                            when {
                                idx < mergeRightIdx - 1 -> updated.add(oldChunks[idx])
                                idx == mergeRightIdx - 1 -> updated.add(merged)
                                idx == mergeRightIdx -> Unit
                                else -> {
                                    val ch = oldChunks[idx]
                                    updated.add(
                                        ch.copy(
                                            start = ch.start + delta,
                                            end = ch.end + delta,
                                            rawStart = ch.rawStart + delta,
                                            rawEnd = ch.rawEnd + delta
                                        )
                                    )
                                }
                            }
                        }
                        return updated to newMediaMatches
                    }
                }
            }
        }
    }

    val segments = buildSegments(newText, newTokens)
    return splitSegmentsIntoChunks(newText, segments, nextChunkId) to newMediaMatches
}

private fun buildLivePreviewFlowItems(
    chunks: List<EditorChunk>,
    sortedMediaTokens: List<MediaTokenInfo>
): List<LivePreviewFlowItem> {
    val out = ArrayList<LivePreviewFlowItem>(chunks.size + sortedMediaTokens.size)
    var mediaCursor = 0
    for (ch in chunks) {
        while (mediaCursor < ch.segmentIndex && mediaCursor < sortedMediaTokens.size) {
            out.add(LivePreviewFlowItem.MediaItem(mediaCursor, sortedMediaTokens[mediaCursor]))
            mediaCursor++
        }
        if ((ch.end > ch.start) || ch.isFinalSegment) {
            out.add(LivePreviewFlowItem.TextChunkItem(ch))
        }
    }
    while (mediaCursor < sortedMediaTokens.size) {
        out.add(LivePreviewFlowItem.MediaItem(mediaCursor, sortedMediaTokens[mediaCursor]))
        mediaCursor++
    }
    return out
}

@Composable
private fun ObsidianLivePreviewChunkField(
    chunkKey: Any,
    fullText: String,
    selection: TextRange,
    dispStart: Int,
    dispEnd: Int,
    rawStart: Int,
    rawEnd: Int,
    isFirstSegment: Boolean,
    isLastSegment: Boolean,
    isSplitContinuation: Boolean,
    hasMediaTokens: Boolean,
    isHistoryApplying: Boolean,
    onConsumeHistoryApplying: () -> Unit,
    primaryColor: Color,
    textColor: Color,
    isDarkBg: Boolean,
    bodyFocusRequester: FocusRequester,
    onRestoreFromIme: (TextFieldValue) -> Unit,
    onCommitEdit: (oldText: String, newVal: TextFieldValue) -> Unit,
    onDeleteLeadingSplitChar: (splitOffset: Int) -> Unit
) {
    val latestFullText by rememberUpdatedState(fullText)
    val latestSelection by rememberUpdatedState(selection)
    val latestDispStart by rememberUpdatedState(dispStart)
    val latestDispEnd by rememberUpdatedState(dispEnd)
    val latestHistoryFlag by rememberUpdatedState(isHistoryApplying)

    val safeStart = dispStart.coerceIn(0, fullText.length)
    val safeEnd = dispEnd.coerceIn(safeStart, fullText.length)
    val segText = fullText.substring(safeStart, safeEnd)
    val safeRawStart = rawStart.coerceIn(0, fullText.length)
    val safeRawEnd = rawEnd.coerceIn(safeRawStart, fullText.length)

    val cursorInsideSeg = selection.start in safeRawStart..safeRawEnd &&
        selection.end in safeRawStart..safeRawEnd
    val localSel = if (cursorInsideSeg) {
        TextRange(
            (selection.start - safeStart).coerceIn(0, segText.length),
            (selection.end - safeStart).coerceIn(0, segText.length)
        )
    } else {
        TextRange(segText.length)
    }
    val vtSel = if (cursorInsideSeg) localSel else TextRange.Zero
    val activeLineStart = remember(cursorInsideSeg, localSel.start, segText.length) {
        if (!cursorInsideSeg) {
            -1
        } else {
            val c = localSel.start.coerceIn(0, segText.length)
            if (c == 0) 0 else segText.lastIndexOf('\n', c - 1).let { if (it == -1) 0 else it + 1 }
        }
    }
    val latestVtSelHolder = remember(chunkKey) { arrayOf(vtSel) }
    latestVtSelHolder[0] = vtSel

    val visualTransformation = remember(
        if (cursorInsideSeg) activeLineStart else -1,
        cursorInsideSeg,
        isDarkBg,
        primaryColor,
        textColor
    ) {
        VisualTransformation { text ->
            val styled = try {
                val result = ObsidianMarkdownEngine.buildLivePreviewAnnotatedString(
                    text = text.text,
                    selection = latestVtSelHolder[0],
                    primaryColor = primaryColor,
                    textColor = textColor,
                    isDarkBg = isDarkBg,
                    hasSelection = cursorInsideSeg
                )
                if (result.length == text.text.length) result else text
            } catch (_: Throwable) {
                text
            }
            TransformedText(styled, OffsetMapping.Identity)
        }
    }

    BasicTextField(
        value = TextFieldValue(text = segText, selection = localSel),
        onValueChange = { rawLocalVal ->
            val curText = latestFullText
            val sStart = latestDispStart.coerceIn(0, curText.length)
            val sEnd = latestDispEnd.coerceIn(sStart, curText.length)
            if (latestHistoryFlag) {
                onConsumeHistoryApplying()
                val restoredText = curText.substring(0, sStart) + rawLocalVal.text + curText.substring(sEnd)
                val restoredSel = TextRange(
                    (sStart + rawLocalVal.selection.start).coerceIn(0, restoredText.length),
                    (sStart + rawLocalVal.selection.end).coerceIn(0, restoredText.length)
                )
                onRestoreFromIme(TextFieldValue(restoredText, restoredSel))
                return@BasicTextField
            }
            val rawGlobalText = curText.substring(0, sStart) + rawLocalVal.text + curText.substring(sEnd)
            val rawGlobalSel = TextRange(
                (sStart + rawLocalVal.selection.start).coerceIn(0, rawGlobalText.length),
                (sStart + rawLocalVal.selection.end).coerceIn(0, rawGlobalText.length)
            )
            val rawNewVal = TextFieldValue(rawGlobalText, rawGlobalSel)
            val newVal = ObsidianMarkdownEngine.handleNewlineAutoContinue(
                TextFieldValue(curText, latestSelection),
                rawNewVal
            )
            onCommitEdit(curText, newVal)
        },
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = textColor,
            fontSize = 16.sp,
            lineHeight = 26.sp
        ),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Default
        ),
        cursorBrush = SolidColor(primaryColor),
        visualTransformation = visualTransformation,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSplitContinuation) {
                    Modifier.onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type == KeyEventType.KeyDown &&
                            keyEvent.key == Key.Backspace &&
                            localSel.collapsed &&
                            localSel.start == 0 &&
                            latestDispStart > 0
                        ) {
                            onDeleteLeadingSplitChar(latestDispStart)
                            true
                        } else {
                            false
                        }
                    }
                } else {
                    Modifier
                }
            )
            .then(
                if (isLastSegment) {
                    Modifier
                        .defaultMinSize(minHeight = if (!hasMediaTokens) 450.dp else 180.dp)
                        .focusRequester(bodyFocusRequester)
                        .testTag("obsidian_live_preview_editor")
                } else {
                    Modifier
                }
            ),
        decorationBox = { innerTextField ->
            if (isFirstSegment && fullText.isEmpty()) {
                Text(
                    "Escreva sua nota livremente em Markdown contínuo...\n" +
                        "# Título grande\n" +
                        "- [ ] Checklist diário\n" +
                        "**Negrito**, *itálico*, ==destaque== e links.",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = textColor.copy(alpha = 0.35f),
                        lineHeight = 26.sp
                    )
                )
            }
            innerTextField()
        }
    )
}

@Composable
private fun BoxScope.NoteQuickNavRailOverlay(
    listState: LazyListState,
    totalItems: Int,
    headings: List<DocumentHeadingItem>,
    isEditMode: Boolean,
    railTopReserveDp: Dp,
    onScrubToFraction: (Float) -> Unit,
    onSelectHeading: (DocumentHeadingItem) -> Unit
) {
    val scrollFraction by remember(listState, totalItems) {
        derivedStateOf {
            computeLazyListScrollFraction(listState, totalItems)
        }
    }
    val activeHeadingId by remember(headings, listState, totalItems) {
        derivedStateOf {
            resolveActiveHeadingId(headings, scrollFraction, isDragging = false)
        }
    }
    val isRailVisible by remember(listState, headings) {
        derivedStateOf {
            listState.canScrollForward || listState.canScrollBackward || headings.isNotEmpty()
        }
    }

    DocumentQuickNavRail(
        headings = headings,
        currentScrollFraction = scrollFraction,
        activeHeadingId = activeHeadingId,
        pageStatusLabel = if (headings.isEmpty()) "Nota" else null,
        isVisible = isRailVisible,
        onScrubToFraction = onScrubToFraction,
        onSelectHeading = onSelectHeading,
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .zIndex(9f)
            .padding(top = railTopReserveDp)
            .windowInsetsPadding(
                WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)
            )
            .padding(bottom = if (isEditMode) 16.dp else 90.dp)
    )
}

/**
 * Modern Media Player Widget for embedded [audio:Title](url) tokens
 * with animated equalizer bars, 26-bar clickable waveform, loop toggle, volume pill, and space-preserving title edit.
 */
@Composable
private fun ObsidianWhatsAppAudioPlayer(
    token: MediaTokenInfo,
    onUpdateTitle: (String) -> Unit,
    onReplace: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val activeAudioState by remember(token.url) {
        NoteAudioPlaybackManager.playbackState
            .map { state ->
                if (NoteAudioPlaybackManager.isCurrentAudio(token.url, token.url)) state else null
            }
            .distinctUntilChanged()
    }.collectAsState(initial = null)
    val isCurrentAudio = activeAudioState != null
    val isPlaying = activeAudioState?.isPlaying == true
    val currentPositionMs = activeAudioState?.currentPositionMs ?: 0
    val totalDurationMs = activeAudioState?.durationMs ?: 0

    var isEditingTitle by remember { mutableStateOf(false) }
    var editedTitle by remember(token.titleOrAlt) { mutableStateOf(token.titleOrAlt) }
    var titleHadFocus by remember { mutableStateOf(false) }
    var volume by remember { mutableFloatStateOf(1.0f) }
    var isLoop by remember { mutableStateOf(false) }
    var showVolumeControl by remember { mutableStateOf(false) }

    LaunchedEffect(activeAudioState?.volume, isCurrentAudio) {
        val stateVolume = activeAudioState?.volume
        if (isCurrentAudio && stateVolume != null) {
            volume = stateVolume
        }
    }

    val isMediaValid = remember(token.url) {
        token.url.isBlank() || MediaStorageHelper.isMediaFileValid(context, token.url)
    }

    if (!isMediaValid && token.url.isNotBlank()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "Áudio não encontrado",
                    tint = MaterialTheme.colorScheme.error
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Arquivo de áudio não encontrado",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = token.titleOrAlt.ifBlank { token.url.substringAfterLast("/") },
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                    )
                }
                IconButton(onClick = onReplace, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = "Substituir áudio ausente",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remover áudio ausente",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        return
    }

    val accent = MaterialTheme.colorScheme.primary
    val isLiteModeEq = com.example.util.LocalCitraLiteMode.current
    val eqPulse = if (isPlaying && !isLiteModeEq) {
        val eqTransition = rememberInfiniteTransition(label = "obsidian_audio_eq")
        eqTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(550),
                repeatMode = RepeatMode.Reverse
            ),
            label = "eqPulse"
        ).value
    } else {
        1.0f
    }
    val waveformHeights = remember(token.url) {
        val seed = (token.url.hashCode().takeIf { it != 0 } ?: 1337)
        List(26) { idx ->
            val v = kotlin.math.abs((seed * (idx + 7) * 31) % 100)
            0.28f + (v / 100f) * 0.72f
        }
    }
    val progress = if (totalDurationMs > 0) (currentPositionMs.toFloat() / totalDurationMs).coerceIn(0f, 1f) else 0f

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top header: music pill + editable title + action icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.14f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isPlaying) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.Bottom,
                                modifier = Modifier.height(14.dp)
                            ) {
                                listOf(0.55f, 1.0f, 0.7f).forEachIndexed { bIdx, base ->
                                    val h = if (bIdx % 2 == 0) base * eqPulse else base * (1.25f - eqPulse * 0.4f)
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height((14f * h.coerceIn(0.25f, 1f)).dp)
                                            .background(accent, RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    if (isEditingTitle) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BasicTextField(
                                value = editedTitle,
                                onValueChange = { editedTitle = it },
                                textStyle = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = {
                                    isEditingTitle = false
                                    onUpdateTitle(editedTitle.trim())
                                }),
                                cursorBrush = SolidColor(accent),
                                modifier = Modifier
                                    .weight(1f)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .onFocusChanged { state ->
                                        if (state.isFocused) {
                                            titleHadFocus = true
                                        } else if (titleHadFocus && isEditingTitle) {
                                            titleHadFocus = false
                                            isEditingTitle = false
                                            if (editedTitle.trim() != token.titleOrAlt) {
                                                onUpdateTitle(editedTitle.trim())
                                            }
                                        }
                                    }
                                    .testTag("obsidian_audio_title_input")
                            )
                            IconButton(
                                onClick = {
                                    isEditingTitle = false
                                    titleHadFocus = false
                                    onUpdateTitle(editedTitle.trim())
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Confirmar nome do áudio",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    editedTitle = token.titleOrAlt
                                    isEditingTitle = true
                                }
                                .padding(vertical = 2.dp, horizontal = 2.dp)
                        ) {
                            Text(
                                text = token.titleOrAlt.ifBlank { "Áudio Gravado" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Renomear áudio",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    Text(
                        text = if (isPlaying) "Reproduzindo agora" else "Áudio incorporado",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onReplace,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = "Substituir áudio",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = {
                        if (isCurrentAudio) {
                            NoteAudioPlaybackManager.stop()
                        }
                        onDelete()
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Remover Áudio", tint = RedAction, modifier = Modifier.size(18.dp))
                }
            }

            // Middle row: 48dp Play/Pause button + 26-bar clickable waveform + tabular timers
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = accent,
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            NoteAudioPlaybackManager.playOrPause(
                                context = context,
                                blockId = token.url,
                                url = token.url,
                                volume = volume,
                                isLoop = isLoop
                            )
                        }
                        .testTag("obsidian_audio_play_pause_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pausar Áudio" else "Reproduzir Áudio",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        waveformHeights.forEachIndexed { barIdx, h ->
                            val barFrac = (barIdx + 1).toFloat() / waveformHeights.size.toFloat()
                            val filled = barFrac <= progress && progress > 0f
                            val animScale = if (isPlaying && barIdx == (progress * waveformHeights.size).toInt()) {
                                0.7f + 0.3f * eqPulse
                            } else 1f
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable {
                                        if (totalDurationMs > 0) {
                                            NoteAudioPlaybackManager.seekTo((barFrac * totalDurationMs).toInt())
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.72f)
                                        .height((26f * h * animScale).coerceIn(5f, 26f).dp)
                                        .background(
                                            color = if (filled) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(3.dp)
                                        )
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val curSec = currentPositionMs / 1000
                        val totSec = totalDurationMs / 1000
                        Text(
                            text = String.format("%02d:%02d", curSec / 60, curSec % 60),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (isPlaying) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = String.format("%02d:%02d", totSec / 60, totSec % 60),
                            fontSize = 11.sp,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Bottom pills: Volume control & Loop toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (showVolumeControl) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { showVolumeControl = !showVolumeControl }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (volume <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Ajustar volume",
                            tint = if (showVolumeControl) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "${(volume * 100).toInt()}%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (showVolumeControl) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (isLoop) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            isLoop = !isLoop
                            if (isCurrentAudio) {
                                NoteAudioPlaybackManager.setLoop(isLoop)
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Repeat,
                            contentDescription = "Alternar repetição",
                            tint = if (isLoop) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isLoop) "Repetir: ON" else "Repetir",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isLoop) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (showVolumeControl) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                    )
                    Slider(
                        value = volume,
                        onValueChange = { newV ->
                            volume = newV
                            NoteAudioPlaybackManager.setVolume(newV)
                        },
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f).height(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Obsidian Resizable Image Widget with 25%, 50%, 75%, 100% sizing, alignment, and space-preserving alt name editing.
 */
@Composable
private fun ObsidianSideBySideImageWidget(
    token: MediaTokenInfo,
    isDarkBg: Boolean,
    onClickFullscreen: () -> Unit,
    onUpdateAlt: (String) -> Unit,
    onReplace: () -> Unit,
    onChangeWidth: (Int) -> Unit,
    onChangeAlign: (String) -> Unit,
    onChangeSideText: (String) -> Unit,
    onDelete: () -> Unit
) {
    var isEditingAlt by remember { mutableStateOf(false) }
    var altDraft by remember(token.titleOrAlt) { mutableStateOf(token.titleOrAlt) }
    var altHadFocus by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Sizing and alignment toolbar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isDarkImageControls = isAppDarkTheme()
                    listOf(25, 50, 75, 100).forEach { width ->
                        val isSelected = token.widthPercent == width
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier.clickable { onChangeWidth(width) }
                        ) {
                            Text(
                                text = "$width%",
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = when {
                                    isDarkImageControls -> Color.White
                                    isSelected -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    listOf(
                        Triple("left", Icons.AutoMirrored.Filled.FormatAlignLeft, "Alinhar à esquerda"),
                        Triple("center", Icons.Default.FormatAlignCenter, "Centralizar"),
                        Triple("right", Icons.AutoMirrored.Filled.FormatAlignRight, "Alinhar à direita")
                    ).forEach { (alignKey, alignIcon, alignDesc) ->
                        val isSelected = token.alignment == alignKey
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier
                                .clickable { onChangeAlign(alignKey) }
                                .testTag("image_align_$alignKey")
                        ) {
                            Icon(
                                imageVector = alignIcon,
                                contentDescription = alignDesc,
                                tint = when {
                                    isDarkImageControls -> Color.White
                                    isSelected -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier
                                    .padding(horizontal = 5.dp, vertical = 3.dp)
                                    .size(16.dp)
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isDarkImageBtns = isAppDarkTheme()
                    IconButton(onClick = onReplace, modifier = Modifier.size(26.dp)) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = "Substituir Imagem",
                            tint = if (isDarkImageBtns) Color.White else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onClickFullscreen, modifier = Modifier.size(26.dp)) {
                        Icon(
                            Icons.Default.Fullscreen,
                            contentDescription = "Tela Cheia",
                            tint = if (isDarkImageBtns) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remover", tint = RedAction, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Image Name / Caption Bar (supports spaces between words cleanly)
            if (isEditingAlt) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BasicTextField(
                        value = altDraft,
                        onValueChange = { altDraft = it },
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium
                        ),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            isEditingAlt = false
                            onUpdateAlt(altDraft.trim())
                        }),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .onFocusChanged { state ->
                                if (state.isFocused) {
                                    altHadFocus = true
                                } else if (altHadFocus && isEditingAlt) {
                                    altHadFocus = false
                                    isEditingAlt = false
                                    if (altDraft.trim() != token.titleOrAlt) {
                                        onUpdateAlt(altDraft.trim())
                                    }
                                }
                            }
                            .testTag("obsidian_image_name_input")
                    )
                    IconButton(
                        onClick = {
                            isEditingAlt = false
                            altHadFocus = false
                            onUpdateAlt(altDraft.trim())
                        },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Confirmar legenda da imagem",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            altDraft = token.titleOrAlt
                            isEditingAlt = true
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("obsidian_image_name_label"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val isDarkCaption = isAppDarkTheme()
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Editar nome da imagem",
                        tint = if (isDarkCaption) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = token.titleOrAlt.ifBlank { "Adicionar nome / legenda da imagem..." },
                        fontSize = 11.sp,
                        fontWeight = if (token.titleOrAlt.isNotBlank()) FontWeight.Medium else FontWeight.Normal,
                        color = when {
                            isDarkCaption -> Color.White.copy(alpha = if (token.titleOrAlt.isNotBlank()) 1f else 0.82f)
                            token.titleOrAlt.isNotBlank() -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Image display: side-by-side with text when width < 100% and aligned left or right
            val context = LocalContext.current
            val isLiteModeImg = com.example.util.LocalCitraLiteMode.current
            val maxImgDimPx = if (isLiteModeImg) {
                com.example.util.DevicePerformanceHelper.LITE_MAX_IMAGE_DIMENSION_PX
            } else {
                1080
            }
            val imageModel = remember(token.url, maxImgDimPx, context) {
                ImageRequest.Builder(context)
                    .data(token.url)
                    .size(maxImgDimPx)
                    .crossfade(false)
                    .build()
            }
            val hasSideText = token.widthPercent < 100 && (token.alignment == "left" || token.alignment == "right")
            val fraction = (token.widthPercent / 100f).coerceIn(0.25f, 0.75f)

            if (hasSideText) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    if (token.alignment == "left") {
                        Box(modifier = Modifier.weight(fraction)) {
                            AsyncImage(
                                model = imageModel,
                                contentDescription = token.titleOrAlt,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 240.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onClickFullscreen() },
                                contentScale = ContentScale.Crop
                            )
                        }
                        OutlinedTextField(
                            value = token.sideText,
                            onValueChange = onChangeSideText,
                            placeholder = { Text("Texto ao lado da imagem...", fontSize = 12.sp) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            singleLine = false,
                            maxLines = 15,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Default
                            ),
                            modifier = Modifier.weight(1f - fraction)
                        )
                    } else {
                        OutlinedTextField(
                            value = token.sideText,
                            onValueChange = onChangeSideText,
                            placeholder = { Text("Texto ao lado da imagem...", fontSize = 12.sp) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            singleLine = false,
                            maxLines = 15,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Default
                            ),
                            modifier = Modifier.weight(1f - fraction)
                        )
                        Box(modifier = Modifier.weight(fraction)) {
                            AsyncImage(
                                model = imageModel,
                                contentDescription = token.titleOrAlt,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 240.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onClickFullscreen() },
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            } else {
                val alignment = when (token.alignment) {
                    "left" -> Alignment.CenterStart
                    "right" -> Alignment.CenterEnd
                    else -> Alignment.Center
                }
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = alignment
                ) {
                    AsyncImage(
                        model = imageModel,
                        contentDescription = token.titleOrAlt,
                        modifier = Modifier
                            .fillMaxWidth((token.widthPercent / 100f).coerceIn(0.25f, 1f))
                            .heightIn(max = 300.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onClickFullscreen() },
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolbarToolButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val isDark = isAppDarkTheme()
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
        shape = RoundedCornerShape(10.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = if (isDark) Color.White else MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun countWordsFast(text: String): Int {
    if (text.isEmpty()) return 0
    var count = 0
    var inWord = false
    for (i in 0 until text.length) {
        if (text[i].isWhitespace()) {
            inWord = false
        } else if (!inWord) {
            inWord = true
            count++
        }
    }
    return count
}
