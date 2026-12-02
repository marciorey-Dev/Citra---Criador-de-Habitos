package com.example.ui.screens.organization.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Category
import com.example.data.model.Habit
import com.example.data.model.Note
import com.example.data.model.Task
import com.example.util.CodeHighlighter
import com.example.util.LatexFormulaRenderer
import java.text.SimpleDateFormat
import java.util.*

/**
 * Fullscreen focused environment for Code or Math blocks with Undo, Redo, Copy, and Paste.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullScreenBlockDialog(
    block: VisualBlock,
    onDismiss: () -> Unit,
    onUpdate: (VisualBlock) -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = remember {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    var textState by remember(block) {
        mutableStateOf(
            when (block) {
                is CodeBlock -> block.code
                is MathBlock -> block.formula
                else -> ""
            }
        )
    }

    var selectedLang by remember(block) {
        mutableStateOf(if (block is CodeBlock) block.language else "kotlin")
    }
    var showLangPicker by remember { mutableStateOf(false) }

    // Undo / Redo history within fullscreen mode
    val historyUndo = remember { mutableStateListOf<String>() }
    val historyRedo = remember { mutableStateListOf<String>() }

    fun updateContent(newVal: String) {
        historyUndo.add(textState)
        if (historyUndo.size > 30) historyUndo.removeAt(0)
        historyRedo.clear()
        textState = newVal
        if (block is CodeBlock) {
            onUpdate(block.copy(code = newVal, language = selectedLang))
        } else if (block is MathBlock) {
            onUpdate(block.copy(formula = newVal))
        }
    }

    fun undo() {
        if (historyUndo.isNotEmpty()) {
            val prev = historyUndo.removeAt(historyUndo.size - 1)
            historyRedo.add(textState)
            textState = prev
            if (block is CodeBlock) onUpdate(block.copy(code = prev))
            else if (block is MathBlock) onUpdate(block.copy(formula = prev))
        }
    }

    fun redo() {
        if (historyRedo.isNotEmpty()) {
            val next = historyRedo.removeAt(historyRedo.size - 1)
            historyUndo.add(textState)
            textState = next
            if (block is CodeBlock) onUpdate(block.copy(code = next))
            else if (block is MathBlock) onUpdate(block.copy(formula = next))
        }
    }

    fun copyToClipboard() {
        val clip = ClipData.newPlainText("Citra Block", textState)
        clipboardManager.setPrimaryClip(clip)
        Toast.makeText(context, "Copiado para a área de transferência!", Toast.LENGTH_SHORT).show()
    }

    fun pasteFromClipboard() {
        val clip = clipboardManager.primaryClip
        if (clip != null && clip.itemCount > 0) {
            val pasteText = clip.getItemAt(0).text?.toString() ?: ""
            if (pasteText.isNotEmpty()) {
                updateContent(textState + pasteText)
                Toast.makeText(context, "Texto colado!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val supportedLanguages = CodeHighlighter.supportedLanguages

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = if (block is CodeBlock) Color(0xFF0F172A) else MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .padding(16.dp)
            ) {
                // Top Action Bar: Language selector above action buttons so long names (e.g. MARKDOWN) never collide
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (block is CodeBlock) Icons.Default.Code else Icons.Default.Functions,
                                contentDescription = null,
                                tint = if (block is CodeBlock) Color(0xFF38BDF8) else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            if (block is CodeBlock) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF1E293B),
                                    modifier = Modifier.clickable { showLangPicker = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = selectedLang.uppercase(),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = Color(0xFF38BDF8)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                                    }
                                }

                                DropdownMenu(
                                    expanded = showLangPicker,
                                    onDismissRequest = { showLangPicker = false },
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    supportedLanguages.forEach { lang ->
                                        DropdownMenuItem(
                                            text = { Text(lang.uppercase()) },
                                            onClick = {
                                                selectedLang = lang
                                                showLangPicker = false
                                                onUpdate(block.copy(language = lang))
                                            }
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Editor Matemático",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    // Action buttons: Undo, Redo, Copy, Paste, Close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(
                            onClick = { undo() },
                            enabled = historyUndo.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Desfazer",
                                tint = if (block is CodeBlock) {
                                    if (historyUndo.isNotEmpty()) Color.White else Color.Gray.copy(alpha = 0.4f)
                                } else {
                                    if (historyUndo.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = { redo() },
                            enabled = historyRedo.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Redo,
                                contentDescription = "Refazer",
                                tint = if (block is CodeBlock) {
                                    if (historyRedo.isNotEmpty()) Color.White else Color.Gray.copy(alpha = 0.4f)
                                } else {
                                    if (historyRedo.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(onClick = { copyToClipboard() }) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copiar",
                                tint = if (block is CodeBlock) Color(0xFF38BDF8) else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(onClick = { pasteFromClipboard() }) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = "Colar",
                                tint = if (block is CodeBlock) Color(0xFF4ADE80) else MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        IconButton(
                            onClick = onDismiss,
                            modifier = if (block is CodeBlock) {
                                Modifier
                                    .size(36.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                            } else {
                                Modifier.size(36.dp)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.FullscreenExit,
                                contentDescription = "Sair da Tela Cheia",
                                tint = if (block is CodeBlock) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (block is CodeBlock) {
                    val codeScrollState = rememberScrollState()
                    val codeFocusRequester = remember { FocusRequester() }
                    val codeVisualTransformation = remember(selectedLang) {
                        com.example.util.CodeHighlightVisualTransformation(selectedLang)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(codeScrollState)
                    ) {
                        OutlinedTextField(
                            value = textState,
                            onValueChange = { updateContent(it) },
                            placeholder = { Text("// Digite ou cole seu código...", color = Color.Gray) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFF8FAFC),
                                lineHeight = 22.sp
                            ),
                            visualTransformation = codeVisualTransformation,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF334155),
                                unfocusedBorderColor = Color(0xFF1E293B)
                            ),
                            minLines = 6,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(codeFocusRequester)
                        )
                        // 14 empty paragraph spaces (14 x 24.dp = 336.dp) strictly inside fullscreen editor for scrolling
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(336.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    codeFocusRequester.requestFocus()
                                }
                        )
                    }
                } else if (block is MathBlock) {
                    val mathScrollState = rememberScrollState()
                    val mathFocusRequester = remember { FocusRequester() }
                    Column(modifier = Modifier.weight(1f)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(mathScrollState)
                        ) {
                            OutlinedTextField(
                                value = textState,
                                onValueChange = { updateContent(it) },
                                placeholder = { Text("Ex: 2^3 + 3/5 = x, \\int, \\sqrt...") },
                                textStyle = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = FontFamily.Serif,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                                ),
                                minLines = 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(mathFocusRequester)
                            )
                            // 14 empty paragraph spaces (14 x 24.dp = 336.dp) strictly inside fullscreen editor for scrolling
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(336.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        mathFocusRequester.requestFocus()
                                    }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        // Real-time formatted preview card
                        val formulaError = remember(textState) {
                            if (textState.isBlank()) null else LatexFormulaRenderer.validateFormula(textState)
                        }
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Pré-visualização Matemática Formatada:", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(6.dp))
                                if (textState.isBlank()) {
                                    Text(
                                        text = "Nenhuma fórmula digitada",
                                        fontSize = 16.sp,
                                        fontFamily = FontFamily.Serif,
                                        fontStyle = FontStyle.Italic,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    LatexFormulaRenderer.LatexFormulaBlockView(
                                        formula = textState,
                                        textColor = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 18.sp,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (formulaError != null) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Aviso de sintaxe: $formulaError",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dialog to insert or edit links with format `url|label` or link to another note.
 */
@Composable
fun LinkEditorDialog(
    initialTarget: String = "",
    initialLabel: String = "",
    allNotes: List<Note>,
    onDismiss: () -> Unit,
    onConfirm: (target: String, label: String) -> Unit
) {
    var target by remember { mutableStateOf(initialTarget) }
    var label by remember { mutableStateOf(initialLabel) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Inserir ou Editar Link", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Vincule a um site da web ou ao título de outra nota existente.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text("URL ou Nome da Nota") },
                    placeholder = { Text("ex: https://meusite.com ou Nota de Estudo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Texto de Exibição (Opcional |)") },
                    placeholder = { Text("ex: Artigo Interessante") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Quick note selector chips
                if (allNotes.isNotEmpty()) {
                    Text("Notas Disponíveis:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    LazyColumn(modifier = Modifier.heightIn(max = 120.dp)) {
                        items(allNotes.take(6)) { note ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clickable {
                                        target = note.title
                                        if (label.isBlank()) label = note.title
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Note, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(note.title, fontSize = 12.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (target.isNotBlank()) {
                        onConfirm(target.trim(), label.trim())
                    }
                },
                enabled = target.isNotBlank()
            ) {
                Text("Aplicar Link")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

/**
 * Parallel In-note Find & Replace Dialog:
 * Supports pure search + navigation ("Anterior"/"Próximo") AND single/batch replacement simultaneously.
 */
@Composable
fun FindReplaceDialog(
    documentText: String,
    onDismiss: () -> Unit,
    onNavigateToMatch: (start: Int, end: Int) -> Unit,
    onReplaceSingle: (start: Int, end: Int, replaceWith: String) -> Unit,
    onReplaceAll: (find: String, replaceWith: String, ignoreCase: Boolean) -> Unit
) {
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var ignoreCase by remember { mutableStateOf(true) }
    var activeMatchIndex by remember { mutableIntStateOf(0) }

    val matches = remember(documentText, findText, ignoreCase) {
        if (findText.isEmpty()) {
            emptyList()
        } else {
            val found = mutableListOf<IntRange>()
            var searchFrom = 0
            while (searchFrom <= documentText.length - findText.length) {
                val idx = documentText.indexOf(findText, startIndex = searchFrom, ignoreCase = ignoreCase)
                if (idx == -1) break
                found.add(idx until (idx + findText.length))
                searchFrom = idx + findText.length.coerceAtLeast(1)
            }
            found
        }
    }

    LaunchedEffect(matches) {
        if (matches.isEmpty()) {
            activeMatchIndex = 0
        } else {
            val clamped = activeMatchIndex.coerceIn(0, matches.lastIndex)
            activeMatchIndex = clamped
            val m = matches[clamped]
            onNavigateToMatch(m.first, m.last + 1)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.FindReplace, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Buscar e Substituir", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = findText,
                    onValueChange = {
                        findText = it
                        activeMatchIndex = 0
                    },
                    label = { Text("Localizar texto") },
                    singleLine = true,
                    trailingIcon = {
                        if (findText.isNotEmpty()) {
                            IconButton(onClick = { findText = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Limpar busca", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("find_replace_query_input")
                )

                // Match counter & Prev/Next navigation + Case sensitivity toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when {
                            findText.isEmpty() -> "Digite para buscar na nota"
                            matches.isEmpty() -> "0 ocorrências"
                            else -> "${activeMatchIndex + 1} de ${matches.size}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (findText.isNotEmpty() && matches.isEmpty()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.testTag("find_replace_counter")
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        FilterChip(
                            selected = !ignoreCase,
                            onClick = { ignoreCase = !ignoreCase },
                            label = { Text("Aa", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            modifier = Modifier.height(30.dp)
                        )
                        IconButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    val prevIdx = if (activeMatchIndex <= 0) matches.lastIndex else activeMatchIndex - 1
                                    activeMatchIndex = prevIdx
                                    val m = matches[prevIdx]
                                    onNavigateToMatch(m.first, m.last + 1)
                                }
                            },
                            enabled = matches.isNotEmpty(),
                            modifier = Modifier.size(34.dp).testTag("find_replace_prev_btn")
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Ocorrência anterior")
                        }
                        IconButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    val nextIdx = (activeMatchIndex + 1) % matches.size
                                    activeMatchIndex = nextIdx
                                    val m = matches[nextIdx]
                                    onNavigateToMatch(m.first, m.last + 1)
                                }
                            },
                            enabled = matches.isNotEmpty(),
                            modifier = Modifier.size(34.dp).testTag("find_replace_next_btn")
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Próxima ocorrência")
                        }
                    }
                }

                HorizontalDivider()

                OutlinedTextField(
                    value = replaceText,
                    onValueChange = { replaceText = it },
                    label = { Text("Substituir por (opcional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("find_replace_replacement_input")
                )

                // Parallel single & batch replace buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (matches.isNotEmpty()) {
                                val target = matches[activeMatchIndex.coerceIn(0, matches.lastIndex)]
                                onReplaceSingle(target.first, target.last + 1, replaceText)
                            }
                        },
                        enabled = matches.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("find_replace_single_btn")
                    ) {
                        Text("Substituir", fontSize = 12.sp, maxLines = 1)
                    }
                    Button(
                        onClick = {
                            if (matches.isNotEmpty()) {
                                onReplaceAll(findText, replaceText, ignoreCase)
                            }
                        },
                        enabled = matches.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("find_replace_all_btn")
                    ) {
                        Text(
                            text = if (matches.isNotEmpty()) "Tudo (${matches.size})" else "Tudo",
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        }
    )
}

/**
 * Dialog to convert a Checklist item into a Task with date.
 */
@Composable
fun ConvertChecklistToTaskDialog(
    initialTitle: String,
    categories: List<Category> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (title: String, category: String, priority: String, dueDate: String) -> Unit
) {
    var taskTitle by remember { mutableStateOf(initialTitle) }
    var selectedCategory by remember { mutableStateOf(categories.firstOrNull()?.name ?: "Geral") }
    var selectedPriority by remember { mutableStateOf("MEDIA") }
    var showCategoryDropdown by remember { mutableStateOf(false) }
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) }
    var dueDate by remember { mutableStateOf(today) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.TaskAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Criar Tarefa do Checklist", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Criação direta de tarefa vinculada e sincronizada com a anotação.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = taskTitle,
                    onValueChange = { taskTitle = it },
                    label = { Text("Título da Tarefa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Category selection dropdown
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = selectedCategory,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Categoria") },
                        trailingIcon = {
                            IconButton(onClick = { showCategoryDropdown = true }) {
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().clickable { showCategoryDropdown = true }
                    )
                    DropdownMenu(
                        expanded = showCategoryDropdown,
                        onDismissRequest = { showCategoryDropdown = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        val allCats = if (categories.isEmpty()) listOf(Category(name = "Geral", emoji = "📁")) else categories
                        allCats.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.name) },
                                onClick = {
                                    selectedCategory = cat.name
                                    showCategoryDropdown = false
                                }
                            )
                        }
                    }
                }

                // Priority selector chips
                Text("Prioridade:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("BAIXA" to "Baixa", "MEDIA" to "Média", "ALTA" to "Alta").forEach { (key, label) ->
                        FilterChip(
                            selected = selectedPriority == key,
                            onClick = { selectedPriority = key },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }

                OutlinedTextField(
                    value = dueDate,
                    onValueChange = { dueDate = it },
                    label = { Text("Data de Prazo (AAAA-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (taskTitle.isNotBlank()) {
                        onConfirm(taskTitle.trim(), selectedCategory, selectedPriority, dueDate.trim())
                    }
                },
                enabled = taskTitle.isNotBlank()
            ) {
                Text("Criar Tarefa Direto")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

/**
 * Dialog to link note to Task, Habit, or Focus Session.
 */
@Composable
fun LinkNoteToEntityDialog(
    tasks: List<Task>,
    habits: List<Habit>,
    onDismiss: () -> Unit,
    onSelectEntity: (description: String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Vincular Nota", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Escolha a que vincular esta anotação:", fontSize = 12.sp)

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelectEntity("Sessão de Foco Arancia")
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🍊", fontSize = 16.sp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Vincular à Sessão de Foco Atual", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                if (tasks.isNotEmpty()) {
                    Text("Vincular a uma Tarefa:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    LazyColumn(modifier = Modifier.heightIn(max = 140.dp)) {
                        items(tasks.take(5)) { task ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clickable { onSelectEntity("Tarefa: ${task.title}") }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.TaskAlt, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(task.title, fontSize = 12.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                if (habits.isNotEmpty()) {
                    Text("Vincular a um Hábito:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    LazyColumn(modifier = Modifier.heightIn(max = 140.dp)) {
                        items(habits.take(5)) { habit ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clickable { onSelectEntity("Hábito: ${habit.title}") }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Repeat, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(habit.title, fontSize = 12.sp, maxLines = 1)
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

/**
 * Dialog to configure and automatically generate a Markdown table (rows x columns).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateTableDialog(
    onDismiss: () -> Unit,
    onConfirm: (rows: Int, cols: Int) -> Unit
) {
    var cols by remember { mutableIntStateOf(3) }
    var rows by remember { mutableIntStateOf(3) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.TableChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Criar Tabela (Estilo Excel)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "Escolha a quantidade de colunas e linhas para gerar a tabela automaticamente:",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Columns Picker
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Colunas:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { if (cols > 1) cols-- },
                                    enabled = cols > 1,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "Diminuir colunas", modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    "$cols",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                IconButton(
                                    onClick = { if (cols < 12) cols++ },
                                    enabled = cols < 12,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Aumentar colunas", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            listOf(2, 3, 4, 5).forEach { c ->
                                FilterChip(
                                    selected = cols == c,
                                    onClick = { cols = c },
                                    label = { Text("$c", fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }

                // Rows Picker
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Linhas de dados:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { if (rows > 1) rows-- },
                                    enabled = rows > 1,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "Diminuir linhas", modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    "$rows",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                IconButton(
                                    onClick = { if (rows < 25) rows++ },
                                    enabled = rows < 25,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Aumentar linhas", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            listOf(2, 3, 5, 10).forEach { r ->
                                FilterChip(
                                    selected = rows == r,
                                    onClick = { rows = r },
                                    label = { Text("$r", fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }

                // Dimensions preview badge
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Grade gerada: $cols colunas × $rows linhas (rolagem lateral Excel)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(rows, cols) }) {
                Text("Criar Tabela")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

data class ToolbarItemDef(
    val id: String,
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

val ALL_TOOLBAR_ITEMS: List<ToolbarItemDef> = listOf(
    // 1º Módulo - Exatamente os 13 itens padrão no topo da barra:
    ToolbarItemDef("bold", "Negrito", Icons.Default.FormatBold),
    ToolbarItemDef("italic", "Itálico", Icons.Default.FormatItalic),
    ToolbarItemDef("inline_code", "Código em Linha", Icons.Default.Code),
    ToolbarItemDef("titles", "Títulos (H1 - H5)", Icons.Default.Title),
    ToolbarItemDef("checklist", "Checklist", Icons.Default.CheckBox),
    ToolbarItemDef("list", "Lista com Marcadores", Icons.AutoMirrored.Filled.FormatListBulleted),
    ToolbarItemDef("code_block", "Bloco de Código", Icons.Default.Code),
    ToolbarItemDef("math", "Fórmula Matemática", Icons.Default.Functions),
    ToolbarItemDef("table", "Tabela Markdown", Icons.Default.TableChart),
    ToolbarItemDef("divider", "Linha Divisória", Icons.Default.HorizontalRule),
    ToolbarItemDef("image", "Imagem", Icons.Default.Image),
    ToolbarItemDef("audio", "Áudio", Icons.Default.Audiotrack),
    ToolbarItemDef("record", "Gravação de Voz", Icons.Default.Mic),
    // 2º Módulo - Itens subsequentes (Tachado, Sublinhado e Destaque em primeiro):
    ToolbarItemDef("strikethrough", "Tachado", Icons.Default.FormatStrikethrough),
    ToolbarItemDef("underline", "Sublinhado", Icons.Default.FormatUnderlined),
    ToolbarItemDef("highlight", "Destaque Marcador", Icons.Default.BorderColor),
    ToolbarItemDef("to_task", "Converter para Tarefa", Icons.Default.AddTask),
    ToolbarItemDef("quote", "Citação", Icons.Default.FormatQuote),
    ToolbarItemDef("callout", "Destaque / Aviso", Icons.Default.Announcement),
    ToolbarItemDef("details", "Bloco Recolhível", Icons.Default.UnfoldMore),
    ToolbarItemDef("pagebreak", "Quebra de Página", Icons.Default.HorizontalSplit),
    ToolbarItemDef("find_replace", "Buscar / Substituir", Icons.Default.FindReplace),
    ToolbarItemDef("link_entity", "Vincular", Icons.Default.Share),
    ToolbarItemDef("pagination", "Paginação", Icons.Default.FormatListNumbered),
    ToolbarItemDef("toc", "Índice Automático", Icons.AutoMirrored.Filled.Toc)
)

@Composable
fun ReorderToolbarDialog(
    initialOrder: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit
) {
    val itemsMap = remember { ALL_TOOLBAR_ITEMS.associateBy { it.id } }
    var currentList by remember(initialOrder) {
        val valid = initialOrder.filter { itemsMap.containsKey(it) }.toMutableList()
        ALL_TOOLBAR_ITEMS.forEach { item ->
            if (!valid.contains(item.id)) valid.add(item.id)
        }
        mutableStateOf(valid.toList())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("Organizar Menu Flutuante", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("1º Módulo: 13 símbolos no topo • 2º Módulo: restante", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
                Text(
                    text = "Arraste com o dedo para cima/baixo ou use as setas para mover itens entre o 1º módulo e o 2º módulo.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(currentList, key = { _, id -> id }) { index, itemId ->
                        val def = itemsMap[itemId] ?: ToolbarItemDef(itemId, itemId, Icons.Default.Build)
                        val isFirstModule = index < 13

                        if (index == 13) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Text(
                                    text = "▼ 2º MÓDULO (SEGUNDA BARRA / MAIS FERRAMENTAS)",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isFirstModule) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isFirstModule) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(index, currentList) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        if (dragAmount.y < -25 && index > 0) {
                                            val mutable = currentList.toMutableList()
                                            val item = mutable.removeAt(index)
                                            mutable.add(index - 1, item)
                                            currentList = mutable
                                        } else if (dragAmount.y > 25 && index < currentList.lastIndex) {
                                            val mutable = currentList.toMutableList()
                                            val item = mutable.removeAt(index)
                                            mutable.add(index + 1, item)
                                            currentList = mutable
                                        }
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragHandle,
                                    contentDescription = "Arraste para mover",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = def.icon,
                                    contentDescription = null,
                                    tint = if (isFirstModule) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = def.title,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (isFirstModule) "1º Módulo (#${index + 1})" else "2º Módulo (#${index + 1})",
                                        fontSize = 10.sp,
                                        color = if (isFirstModule) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (index > 0) {
                                            val mutable = currentList.toMutableList()
                                            val item = mutable.removeAt(index)
                                            mutable.add(index - 1, item)
                                            currentList = mutable
                                        }
                                    },
                                    enabled = index > 0,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowUp,
                                        contentDescription = "Mover para cima",
                                        tint = if (index > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (index < currentList.lastIndex) {
                                            val mutable = currentList.toMutableList()
                                            val item = mutable.removeAt(index)
                                            mutable.add(index + 1, item)
                                            currentList = mutable
                                        }
                                    },
                                    enabled = index < currentList.lastIndex,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Mover para baixo",
                                        tint = if (index < currentList.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start
                ) {
                    TextButton(
                        onClick = {
                            currentList = ALL_TOOLBAR_ITEMS.map { it.id }
                        }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Restaurar Padrão", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(currentList)
                    onDismiss()
                }
            ) {
                Text("Salvar Ordem")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}


