package com.example.ui.screens.organization.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.theme.GreenAccent
import com.example.ui.theme.isAppDarkTheme
import com.example.util.CodeHighlighter
import com.example.util.DevicePerformanceHelper
import com.example.util.InlineMarkdownHelper
import com.example.util.LatexFormulaRenderer
import com.example.util.LocalCitraLiteMode
import com.example.util.MathBeautifier
import com.example.util.NoteAudioPlaybackManager
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Visual renderer for individual Markdown blocks with smooth inline formatting,
 * dynamic tables, Prism.js code highlight, real-time math beautification,
 * audio player, image resizer, full-screen viewing, and list/checklist navigation loops.
 */
@Composable
fun VisualBlockItem(
    block: VisualBlock,
    isDarkBg: Boolean,
    showPlaceholder: Boolean,
    focusRequester: FocusRequester?,
    onFocusGained: () -> Unit,
    onEnterPressed: () -> Unit,
    onBackspaceOnEmpty: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onLinkClick: (String) -> Unit,
    onLongPressChecklist: ((ChecklistBlock) -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onReplaceMedia: (() -> Unit)? = null,
    onUpdate: (VisualBlock) -> Unit,
    onDelete: () -> Unit,
    isReadOnly: Boolean = false
) {
    val context = LocalContext.current
    val textColor = if (isDarkBg) Color.White else MaterialTheme.colorScheme.onSurface
    val mutedActionColor = if (isDarkBg) Color.White.copy(alpha = 0.85f) else Color.Gray
    var showLangPicker by remember { mutableStateOf(false) }
    var isImageFullscreen by remember { mutableStateOf(false) }

    when (block) {
        is HeadingBlock -> {
            val fontSize = when (block.level) {
                1 -> 24.sp
                2 -> 20.sp
                3 -> 17.sp
                4 -> 15.sp
                else -> 13.sp
            }
            var isEditing by remember { mutableStateOf(block.text.isEmpty()) }
            var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
            val linkAccent = MaterialTheme.colorScheme.primary
            val annotated = remember(block.text, isDarkBg, linkAccent) {
                InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = linkAccent)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onFocusGained() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isEditing || block.text.isEmpty()) {
                    OutlinedTextField(
                        value = block.text,
                        onValueChange = { input ->
                            if (input.isEmpty() && block.text.isEmpty()) {
                                onBackspaceOnEmpty()
                            } else if (input.contains("\n")) {
                                val clean = input.replace("\n", "")
                                onUpdate(block.copy(text = clean))
                                onEnterPressed()
                            } else {
                                onUpdate(block.copy(text = input))
                            }
                        },
                        placeholder = {
                            Text(
                                "Título H${block.level}...",
                                fontSize = fontSize,
                                fontWeight = FontWeight.Bold,
                                color = textColor.copy(alpha = 0.4f)
                            )
                        },
                        textStyle = MaterialTheme.typography.titleLarge.copy(
                            fontSize = fontSize,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                            .onFocusChanged {
                                if (!it.isFocused && block.text.isNotBlank()) isEditing = false
                            }
                    )
                } else {
                    Text(
                        text = annotated,
                        fontSize = fontSize,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        onTextLayout = { layoutResult = it },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .pointerInput(block.text) {
                                detectTapGestures { pos ->
                                    val offset = layoutResult?.getOffsetForPosition(pos) ?: -1
                                    if (offset != -1) {
                                        val links = annotated.getStringAnnotations("LINK", offset, offset)
                                        if (links.isNotEmpty()) {
                                            onLinkClick(links.first().item)
                                            return@detectTapGestures
                                        }
                                    }
                                    isEditing = true
                                    onFocusGained()
                                }
                            }
                    )
                }

                IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Remover bloco", tint = mutedActionColor, modifier = Modifier.size(15.dp))
                }
            }
        }

        is TextBlock -> {
            var isEditing by remember { mutableStateOf(block.text.isEmpty()) }
            var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
            val linkAccent = MaterialTheme.colorScheme.primary
            val annotated = remember(block.text, isDarkBg, linkAccent) {
                InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = linkAccent)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged {
                        if (it.isFocused) {
                            onFocusGained()
                        }
                    },
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier.weight(1f)
                ) {
                    if (isEditing || block.text.isEmpty()) {
                        OutlinedTextField(
                            value = block.text,
                            onValueChange = { input ->
                                if (input.isEmpty() && block.text.isEmpty()) {
                                    onBackspaceOnEmpty()
                                } else if (input.contains("\n")) {
                                    val parts = input.split("\n", limit = 2)
                                    onUpdate(block.copy(text = parts[0]))
                                    onEnterPressed()
                                } else {
                                    onUpdate(block.copy(text = input))
                                }
                            },
                            placeholder = {
                                if (showPlaceholder) {
                                    Text("Escreva algo (suporta **negrito**, *itálico*, links)...", color = textColor.copy(alpha = 0.45f))
                                }
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = textColor),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                                .onFocusChanged {
                                    if (!it.isFocused && block.text.isNotBlank()) {
                                        isEditing = false
                                    }
                                }
                        )
                    } else {
                        // Smooth visual display: hides symbols and makes links clickable
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyMedium.copy(color = textColor),
                            onTextLayout = { layoutResult = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .pointerInput(block.text) {
                                    detectTapGestures(
                                        onTap = { pos ->
                                            val offset = layoutResult?.getOffsetForPosition(pos) ?: -1
                                            if (offset != -1) {
                                                val links = annotated.getStringAnnotations("LINK", offset, offset)
                                                if (links.isNotEmpty()) {
                                                    onLinkClick(links.first().item)
                                                    return@detectTapGestures
                                                }
                                            }
                                            isEditing = true
                                            onFocusGained()
                                        }
                                    )
                                }
                        )
                    }
                }

                if (block.text.isNotBlank()) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Remover", tint = Color.Gray.copy(alpha = 0.5f), modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        is ChecklistBlock -> {
            var isEditing by remember { mutableStateOf(block.text.isEmpty()) }
            var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
            val linkAccent = MaterialTheme.colorScheme.primary
            val annotated = remember(block.text, isDarkBg, linkAccent) {
                InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = linkAccent)
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isDarkBg) Color.Black.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, top = 2.dp, bottom = 2.dp)
                    .onFocusChanged { if (it.isFocused) onFocusGained() }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onLongPress = {
                                onLongPressChecklist?.invoke(block)
                            }
                        )
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = block.isChecked,
                        onCheckedChange = { onUpdate(block.copy(isChecked = it)) },
                        colors = CheckboxDefaults.colors(checkedColor = GreenAccent),
                        modifier = Modifier.size(36.dp)
                    )

                    if (isEditing || block.text.isEmpty()) {
                        OutlinedTextField(
                            value = block.text,
                            onValueChange = { input ->
                                if (input.isEmpty() && block.text.isEmpty()) {
                                    onBackspaceOnEmpty()
                                } else if (input.contains("\n")) {
                                    val parts = input.split("\n", limit = 2)
                                    onUpdate(block.copy(text = parts[0]))
                                    onEnterPressed()
                                } else {
                                    onUpdate(block.copy(text = input))
                                }
                            },
                            placeholder = { Text("Item de verificação...", color = textColor.copy(alpha = 0.4f)) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = if (block.isChecked) textColor.copy(alpha = 0.45f) else textColor,
                                textDecoration = if (block.isChecked) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                                .onFocusChanged {
                                    if (!it.isFocused && block.text.isNotBlank()) isEditing = false
                                }
                        )
                    } else {
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = if (block.isChecked) textColor.copy(alpha = 0.45f) else textColor,
                                textDecoration = if (block.isChecked) TextDecoration.LineThrough else TextDecoration.None
                            ),
                            onTextLayout = { layoutResult = it },
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp)
                                .pointerInput(block.text) {
                                    detectTapGestures { pos ->
                                        val offset = layoutResult?.getOffsetForPosition(pos) ?: -1
                                        if (offset != -1) {
                                            val links = annotated.getStringAnnotations("LINK", offset, offset)
                                            if (links.isNotEmpty()) {
                                                onLinkClick(links.first().item)
                                                return@detectTapGestures
                                            }
                                        }
                                        isEditing = true
                                        onFocusGained()
                                    }
                                }
                        )
                    }

                    IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Remover", tint = mutedActionColor, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        is BulletBlock -> {
            var isEditing by remember { mutableStateOf(block.text.isEmpty()) }
            var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
            val linkAccent = MaterialTheme.colorScheme.primary
            val annotated = remember(block.text, isDarkBg, linkAccent) {
                InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = linkAccent)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, top = 2.dp, bottom = 2.dp)
                    .onFocusChanged { if (it.isFocused) onFocusGained() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("•", fontSize = 20.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.ExtraBold)
                Spacer(modifier = Modifier.width(8.dp))

                if (isEditing || block.text.isEmpty()) {
                    OutlinedTextField(
                        value = block.text,
                        onValueChange = { input ->
                            if (input.isEmpty() && block.text.isEmpty()) {
                                onBackspaceOnEmpty()
                            } else if (input.contains("\n")) {
                                val parts = input.split("\n", limit = 2)
                                onUpdate(block.copy(text = parts[0]))
                                onEnterPressed()
                            } else {
                                onUpdate(block.copy(text = input))
                            }
                        },
                        placeholder = { Text("Tópico...", color = textColor.copy(alpha = 0.4f)) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = textColor),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                            .onFocusChanged {
                                if (!it.isFocused && block.text.isNotBlank()) isEditing = false
                            }
                    )
                } else {
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodyMedium.copy(color = textColor),
                        onTextLayout = { layoutResult = it },
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp)
                            .pointerInput(block.text) {
                                detectTapGestures { pos ->
                                    val offset = layoutResult?.getOffsetForPosition(pos) ?: -1
                                    if (offset != -1) {
                                        val links = annotated.getStringAnnotations("LINK", offset, offset)
                                        if (links.isNotEmpty()) {
                                            onLinkClick(links.first().item)
                                            return@detectTapGestures
                                        }
                                    }
                                    isEditing = true
                                    onFocusGained()
                                }
                            }
                    )
                }

                IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Remover", tint = mutedActionColor, modifier = Modifier.size(14.dp))
                }
            }
        }

        is NumberedBlock -> {
            var isEditing by remember { mutableStateOf(block.text.isEmpty()) }
            var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
            val linkAccent = MaterialTheme.colorScheme.primary
            val annotated = remember(block.text, isDarkBg, linkAccent) {
                InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = linkAccent)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, top = 2.dp, bottom = 2.dp)
                    .onFocusChanged { if (it.isFocused) onFocusGained() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = block.marker,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.width(8.dp))

                if (isEditing || block.text.isEmpty()) {
                    OutlinedTextField(
                        value = block.text,
                        onValueChange = { input ->
                            if (input.isEmpty() && block.text.isEmpty()) {
                                onBackspaceOnEmpty()
                            } else if (input.contains("\n")) {
                                val parts = input.split("\n", limit = 2)
                                onUpdate(block.copy(text = parts[0]))
                                onEnterPressed()
                            } else {
                                onUpdate(block.copy(text = input))
                            }
                        },
                        placeholder = { Text("Item...", color = textColor.copy(alpha = 0.4f)) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = textColor),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                            .onFocusChanged {
                                if (!it.isFocused && block.text.isNotBlank()) isEditing = false
                            }
                    )
                } else {
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodyMedium.copy(color = textColor),
                        onTextLayout = { layoutResult = it },
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp)
                            .pointerInput(block.text) {
                                detectTapGestures { pos ->
                                    val offset = layoutResult?.getOffsetForPosition(pos) ?: -1
                                    if (offset != -1) {
                                        val links = annotated.getStringAnnotations("LINK", offset, offset)
                                        if (links.isNotEmpty()) {
                                            onLinkClick(links.first().item)
                                            return@detectTapGestures
                                        }
                                    }
                                    isEditing = true
                                    onFocusGained()
                                }
                            }
                    )
                }

                IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Remover", tint = mutedActionColor, modifier = Modifier.size(14.dp))
                }
            }
        }

        is QuoteBlock -> {
            var isEditing by remember { mutableStateOf(block.text.isEmpty()) }
            var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
            val linkAccent = MaterialTheme.colorScheme.primary
            val annotated = remember(block.text, isDarkBg, linkAccent) {
                InlineMarkdownHelper.parseInlineFormatting(block.text, isDark = isDarkBg, linkColor = linkAccent)
            }

            Surface(
                shape = RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp),
                color = if (isDarkBg) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                        shape = RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp)
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(36.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                    )
                    Spacer(modifier = Modifier.width(8.dp))

                    if (isEditing || block.text.isEmpty()) {
                        OutlinedTextField(
                            value = block.text,
                            onValueChange = { input ->
                                if (input.isEmpty() && block.text.isEmpty()) {
                                    onBackspaceOnEmpty()
                                } else if (input.contains("\n")) {
                                    val parts = input.split("\n", limit = 2)
                                    onUpdate(block.copy(text = parts[0]))
                                    onEnterPressed()
                                } else {
                                    onUpdate(block.copy(text = input))
                                }
                            },
                            placeholder = { Text("Citação em destaque...", fontStyle = FontStyle.Italic, color = textColor.copy(alpha = 0.4f)) },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic, color = textColor),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                                .onFocusChanged {
                                    if (!it.isFocused && block.text.isNotBlank()) isEditing = false
                                }
                        )
                    } else {
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic, color = textColor),
                            onTextLayout = { layoutResult = it },
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp)
                                .pointerInput(block.text) {
                                    detectTapGestures { pos ->
                                        val offset = layoutResult?.getOffsetForPosition(pos) ?: -1
                                        if (offset != -1) {
                                            val links = annotated.getStringAnnotations("LINK", offset, offset)
                                            if (links.isNotEmpty()) {
                                                onLinkClick(links.first().item)
                                                return@detectTapGestures
                                            }
                                        }
                                        isEditing = true
                                        onFocusGained()
                                    }
                                }
                        )
                    }

                    IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Remover", tint = mutedActionColor, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        is CodeBlock -> {
            val codeVisualTransformation = remember(block.language) {
                com.example.util.CodeHighlightVisualTransformation(block.language)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF0F172A),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFF1E293B),
                                modifier = if (!isReadOnly) Modifier.clickable { showLangPicker = true } else Modifier
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(block.language.uppercase(), color = Color(0xFF38BDF8), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    if (!isReadOnly) {
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            if (!isReadOnly) {
                                DropdownMenu(
                                    expanded = showLangPicker,
                                    onDismissRequest = { showLangPicker = false },
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    CodeHighlighter.supportedLanguages.forEach { lang ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = lang.uppercase(),
                                                    fontWeight = if (lang.equals(block.language, ignoreCase = true)) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (lang.equals(block.language, ignoreCase = true)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                showLangPicker = false
                                                onUpdate(block.copy(language = lang))
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Copiar código diretamente sem abrir tela cheia
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copiar Código",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        val clip = ClipData.newPlainText("Código", block.code)
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(clip)
                                        Toast.makeText(context, "Código copiado!", Toast.LENGTH_SHORT).show()
                                    }
                            )
                            // Botão de tela cheia sem área circular, apenas ícone com espaçamento confortável
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Tela Cheia",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier
                                    .size(19.dp)
                                    .clickable { onToggleFullscreen() }
                            )
                            if (!isReadOnly) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remover",
                                    tint = Color.LightGray,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clickable { onDelete() }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    if (isReadOnly) {
                        val highlightedCode = remember(block.code, block.language) {
                            CodeHighlighter.highlight(block.code, block.language)
                        }
                        Text(
                            text = highlightedCode,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = Color(0xFFF8FAFC),
                            lineHeight = 18.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        )
                    } else {
                        BasicTextField(
                            value = block.code,
                            onValueChange = { input ->
                                if (input.isEmpty() && block.code.isEmpty()) {
                                    onBackspaceOnEmpty()
                                } else {
                                    onUpdate(block.copy(code = input))
                                }
                            },
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFF8FAFC),
                                lineHeight = 18.sp
                            ),
                            visualTransformation = codeVisualTransformation,
                            cursorBrush = SolidColor(Color(0xFF38BDF8)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                        )
                    }
                }
            }
        }

        is MathBlock -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDarkBg) Color.Black.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Equação Matemática", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Copiar fórmula matemática diretamente sem abrir tela cheia
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copiar Fórmula",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        val clip = ClipData.newPlainText("Fórmula", block.formula)
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(clip)
                                        Toast.makeText(context, "Fórmula copiada!", Toast.LENGTH_SHORT).show()
                                    }
                            )
                            // Botão de tela cheia sem área circular, apenas ícone com espaçamento confortável
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Tela Cheia",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(19.dp)
                                    .clickable { onToggleFullscreen() }
                            )
                            if (!isReadOnly) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remover",
                                    tint = mutedActionColor,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clickable { onDelete() }
                                )
                            }
                        }
                    }

                    if (isReadOnly) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            LatexFormulaRenderer.LatexFormulaBlockView(
                                formula = block.formula.ifBlank { "E = mc^2" },
                                textColor = if (isDarkBg) Color(0xFFFDE047) else Color(0xFF9A3412),
                                fontSize = 17.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = block.formula,
                            onValueChange = { input ->
                                if (input.isEmpty() && block.formula.isEmpty()) {
                                    onBackspaceOnEmpty()
                                } else {
                                    val addedNewline = input.count { it == '\n' } > block.formula.count { it == '\n' }
                                    val isMultiLinePaste = input.count { it == '\n' } > 1 || (input.length - block.formula.length) > 1
                                    val hasUnclosedEnv = Regex("\\\\begin\\s*\\{").findAll(block.formula).count() >
                                        Regex("\\\\end\\s*\\{").findAll(block.formula).count()
                                    if (addedNewline && !isMultiLinePaste && !hasUnclosedEnv) {
                                        if (!block.formula.contains("\n")) {
                                            onUpdate(block.copy(formula = input.replace("\n", "")))
                                            onEnterPressed()
                                        } else if (input.endsWith("\n")) {
                                            onUpdate(block.copy(formula = input.dropLast(1)))
                                            onEnterPressed()
                                        } else {
                                            onUpdate(block.copy(formula = input))
                                        }
                                    } else {
                                        onUpdate(block.copy(formula = input))
                                    }
                                }
                            },
                            placeholder = { Text("Ex: E = mc^2 ou \\frac{a}{b} ou \\ce{H2O}") },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Serif),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (block.formula.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                LatexFormulaRenderer.LatexFormulaBlockView(
                                    formula = block.formula,
                                    textColor = if (isDarkBg) Color(0xFFFDE047) else Color(0xFF9A3412),
                                    fontSize = 17.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        is TableBlock -> {
            ExcelTableEditor(
                block = block,
                isDarkBg = isDarkBg,
                onUpdate = onUpdate,
                onDelete = onDelete
            )
        }

        is DividerBlock -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                IconButton(onClick = onDelete, modifier = Modifier.size(20.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Remover", tint = mutedActionColor, modifier = Modifier.size(12.dp))
                }
            }
        }

        is PageBreakBlock -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "Quebra de Página",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDarkBg) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                IconButton(onClick = onDelete, modifier = Modifier.size(20.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Remover", tint = mutedActionColor, modifier = Modifier.size(12.dp))
                }
            }
        }

        is ImageBlock -> {
            var isEditingAlt by remember(block.id) { mutableStateOf(false) }
            var altDraft by remember(block.id, block.alt) { mutableStateOf(block.alt) }
            var hadAltFocus by remember { mutableStateOf(false) }

            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            if (isEditingAlt) {
                                BasicTextField(
                                    value = altDraft,
                                    onValueChange = { altDraft = it },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Sentences,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            isEditingAlt = false
                                            hadAltFocus = false
                                            val clean = altDraft.trim()
                                            if (clean != block.alt) onUpdate(block.copy(alt = clean))
                                        }
                                    ),
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    decorationBox = { inner ->
                                        Box {
                                            if (altDraft.isEmpty()) {
                                                Text(
                                                    "Nome da imagem...",
                                                    fontSize = 12.sp,
                                                    color = if (isDarkBg) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                            }
                                            inner()
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                hadAltFocus = true
                                            } else if (hadAltFocus) {
                                                hadAltFocus = false
                                                isEditingAlt = false
                                                val clean = altDraft.trim()
                                                if (clean != block.alt) onUpdate(block.copy(alt = clean))
                                            }
                                        }
                                        .testTag("visual_image_name_input")
                                )
                                IconButton(
                                    onClick = {
                                        isEditingAlt = false
                                        hadAltFocus = false
                                        val clean = altDraft.trim()
                                        if (clean != block.alt) onUpdate(block.copy(alt = clean))
                                    },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = "Salvar nome da imagem", tint = GreenAccent, modifier = Modifier.size(15.dp))
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clickable {
                                            altDraft = block.alt
                                            isEditingAlt = true
                                        }
                                        .testTag("visual_image_name_label")
                                ) {
                                    Text(
                                        text = block.alt.ifBlank { "Imagem" },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDarkBg) Color.White else MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Editar nome da imagem",
                                        tint = if (isDarkBg) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            // Replace image button
                            IconButton(
                                onClick = { onReplaceMedia?.invoke() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    Icons.Default.ArrowDownward,
                                    contentDescription = "Substituir Imagem",
                                    tint = if (isDarkBg) Color.White else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            // Fullscreen View button
                            if (block.url.isNotBlank()) {
                                IconButton(
                                    onClick = { isImageFullscreen = true },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Fullscreen,
                                        contentDescription = "Tela Cheia",
                                        tint = if (isDarkBg) Color.White else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            // Alignment toggles (Left, Center, Right)
                            listOf(
                                Triple("left", Icons.AutoMirrored.Filled.FormatAlignLeft, "Alinhar à esquerda"),
                                Triple("center", Icons.Default.FormatAlignCenter, "Centralizar"),
                                Triple("right", Icons.AutoMirrored.Filled.FormatAlignRight, "Alinhar à direita")
                            ).forEach { (alignKey, alignIcon, alignDesc) ->
                                val isSelected = block.alignment == alignKey
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .clickable { onUpdate(block.copy(alignment = alignKey)) }
                                        .testTag("visual_image_align_$alignKey")
                                ) {
                                    Icon(
                                        imageVector = alignIcon,
                                        contentDescription = alignDesc,
                                        tint = when {
                                            isDarkBg -> Color.White
                                            isSelected -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier
                                            .padding(horizontal = 5.dp, vertical = 3.dp)
                                            .size(16.dp)
                                    )
                                }
                            }

                            IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Remover", tint = mutedActionColor, modifier = Modifier.size(14.dp))
                            }
                        }
                    }

                    // Width percent selector (25%, 50%, 75%, 100%)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(25, 50, 75, 100).forEach { pct ->
                            FilterChip(
                                selected = block.widthPercent == pct,
                                onClick = { onUpdate(block.copy(widthPercent = pct)) },
                                label = { Text("$pct%", fontSize = 10.sp) }
                            )
                        }
                    }

                    // Side-by-side or Centered image preview
                    if (block.url.isNotBlank()) {
                        val isLiteModeImg = LocalCitraLiteMode.current
                        val maxImgDimPx = if (isLiteModeImg) DevicePerformanceHelper.LITE_MAX_IMAGE_DIMENSION_PX else 1080
                        val imageModel = remember(block.url, maxImgDimPx, context) {
                            ImageRequest.Builder(context)
                                .data(block.url)
                                .size(maxImgDimPx)
                                .crossfade(false)
                                .build()
                        }
                        val hasSideText = block.widthPercent < 100 && (block.alignment == "left" || block.alignment == "right")
                        val imageFraction = (block.widthPercent / 100f).coerceIn(0.25f, 0.75f)

                        if (hasSideText) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                if (block.alignment == "left") {
                                    Box(modifier = Modifier.weight(imageFraction)) {
                                        AsyncImage(
                                            model = imageModel,
                                            contentDescription = "Imagem",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 220.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { isImageFullscreen = true }
                                        )
                                    }
                                    OutlinedTextField(
                                        value = block.sideText,
                                        onValueChange = { onUpdate(block.copy(sideText = it)) },
                                        placeholder = { Text("Texto ao lado da imagem...", fontSize = 12.sp) },
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                        singleLine = false,
                                        maxLines = 15,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Sentences,
                                            imeAction = ImeAction.Default
                                        ),
                                        modifier = Modifier.weight(1f - imageFraction)
                                    )
                                } else {
                                    OutlinedTextField(
                                        value = block.sideText,
                                        onValueChange = { onUpdate(block.copy(sideText = it)) },
                                        placeholder = { Text("Texto ao lado da imagem...", fontSize = 12.sp) },
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                        singleLine = false,
                                        maxLines = 15,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Sentences,
                                            imeAction = ImeAction.Default
                                        ),
                                        modifier = Modifier.weight(1f - imageFraction)
                                    )
                                    Box(modifier = Modifier.weight(imageFraction)) {
                                        AsyncImage(
                                            model = imageModel,
                                            contentDescription = "Imagem",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 220.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { isImageFullscreen = true }
                                        )
                                    }
                                }
                            }
                        } else {
                            val alignArrangement = when (block.alignment) {
                                "left" -> Arrangement.Start
                                "right" -> Arrangement.End
                                else -> Arrangement.Center
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = alignArrangement) {
                                AsyncImage(
                                    model = imageModel,
                                    contentDescription = "Imagem",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth(block.widthPercent / 100f)
                                        .heightIn(max = 260.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { isImageFullscreen = true }
                                )
                            }
                        }
                    }
                }
            }

            // Fullscreen dialog for Image (pinch-to-zoom 1x..4x, double-tap zoom, 2D pan)
            if (isImageFullscreen) {
                Dialog(
                    onDismissRequest = { isImageFullscreen = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    var fsScale by remember { mutableFloatStateOf(1f) }
                    var fsPan by remember { mutableStateOf(Offset.Zero) }
                    var fsBoxSize by remember { mutableStateOf(IntSize.Zero) }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.95f))
                            .clipToBounds()
                            .onSizeChanged { fsBoxSize = it }
                            .pointerInput(fsBoxSize) {
                                detectTapGestures(
                                    onDoubleTap = { tapOffset ->
                                        if (fsScale > 1.15f) {
                                            fsScale = 1f
                                            fsPan = Offset.Zero
                                        } else {
                                            val target = 2.5f
                                            val center = Offset(fsBoxSize.width / 2f, fsBoxSize.height / 2f)
                                            val maxX = (fsBoxSize.width * (target - 1f)) / 2f
                                            val maxY = (fsBoxSize.height * (target - 1f)) / 2f
                                            val rawPan = (center - tapOffset) * (target - 1f)
                                            fsScale = target
                                            fsPan = Offset(
                                                x = rawPan.x.coerceIn(-maxX, maxX),
                                                y = rawPan.y.coerceIn(-maxY, maxY)
                                            )
                                        }
                                    }
                                )
                            }
                            .pointerInput(fsBoxSize) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val updated = (fsScale * zoom).coerceIn(1f, 4f)
                                    fsScale = updated
                                    if (updated <= 1.02f) {
                                        fsPan = Offset.Zero
                                    } else {
                                        val maxX = (fsBoxSize.width * (updated - 1f)) / 2f
                                        val maxY = (fsBoxSize.height * (updated - 1f)) / 2f
                                        fsPan = Offset(
                                            x = (fsPan.x + pan.x).coerceIn(-maxX, maxX),
                                            y = (fsPan.y + pan.y).coerceIn(-maxY, maxY)
                                        )
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = block.url,
                            contentDescription = "Imagem em tela cheia",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                                .graphicsLayer(
                                    scaleX = fsScale,
                                    scaleY = fsScale,
                                    translationX = fsPan.x,
                                    translationY = fsPan.y
                                )
                        )

                        IconButton(
                            onClick = { isImageFullscreen = false },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(24.dp)
                                .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Fechar tela cheia", tint = Color.White)
                        }
                    }
                }
            }
        }

        is AudioBlock -> {
            AudioBlockPlayer(
                block = block,
                onUpdate = onUpdate,
                onReplace = onReplaceMedia,
                onDelete = onDelete
            )
        }

        is CalloutBlock -> {
            val (bgColor, borderColor, icon, titleText) = when (block.type) {
                "tip" -> Quadruple(Color(0xFFECFDF5), Color(0xFF10B981), Icons.Default.Lightbulb, "DICA")
                "warning" -> Quadruple(Color(0xFFFFFBEB), Color(0xFFF59E0B), Icons.Default.Warning, "AVISO")
                "important" -> Quadruple(Color(0xFFFEF2F2), Color(0xFFEF4444), Icons.Default.Error, "IMPORTANTE")
                else -> Quadruple(Color(0xFFEFF6FF), Color(0xFF3B82F6), Icons.Default.Info, "INFO")
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = bgColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, borderColor, RoundedCornerShape(10.dp))
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, contentDescription = null, tint = borderColor, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(titleText, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = borderColor)
                        }

                        IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Remover", tint = mutedActionColor, modifier = Modifier.size(14.dp))
                        }
                    }

                    OutlinedTextField(
                        value = block.text,
                        onValueChange = { input ->
                            if (input.isEmpty() && block.text.isEmpty()) {
                                onBackspaceOnEmpty()
                            } else if (input.contains("\n")) {
                                onUpdate(block.copy(text = input.replace("\n", "")))
                                onEnterPressed()
                            } else {
                                onUpdate(block.copy(text = input))
                            }
                        },
                        placeholder = { Text("Texto do aviso...") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF1E293B)),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        is ToggleBlock -> {
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onUpdate(block.copy(isExpanded = !block.isExpanded)) }
                        ) {
                            Icon(
                                if (block.isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            OutlinedTextField(
                                value = block.title,
                                onValueChange = { onUpdate(block.copy(title = it)) },
                                placeholder = { Text("Título recolhível...") },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, color = textColor),
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Remover", tint = mutedActionColor, modifier = Modifier.size(14.dp))
                        }
                    }

                    AnimatedVisibility(visible = block.isExpanded) {
                        Column {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            OutlinedTextField(
                                value = block.content,
                                onValueChange = { onUpdate(block.copy(content = it)) },
                                placeholder = { Text("Conteúdo recolhível...") },
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = textColor),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

/**
 * WhatsApp-style Audio block player with progress waveform bar, scrubbing,
 * inline title editing, elapsed/total time, and volume/loop toggles.
 */
@Composable
private fun AudioBlockPlayer(
    block: AudioBlock,
    onUpdate: (AudioBlock) -> Unit,
    onReplace: (() -> Unit)? = null,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var effectiveUrl by remember(block.url) { mutableStateOf(block.url) }

    LaunchedEffect(block.url) {
        if (block.url.isNotBlank()) {
            val resolved = com.example.util.MediaStorageHelper.resolveOrSelfHealMediaPath(context, block.url)
            if (resolved != null && resolved != block.url) {
                effectiveUrl = resolved
                onUpdate(block.copy(url = resolved))
            } else if (resolved != null) {
                effectiveUrl = resolved
            }
        }
    }

    val playbackState by remember(block.id, effectiveUrl) {
        val normTarget = effectiveUrl.trim().removePrefix("file://").removeSuffix("/")
        NoteAudioPlaybackManager.playbackState
            .map { s ->
                val isMatch = s.playingBlockId == block.id ||
                    (s.currentUrl.isNotBlank() &&
                        s.currentUrl.trim().removePrefix("file://").removeSuffix("/")
                            .equals(normTarget, ignoreCase = true))
                if (isMatch) s else null
            }
            .distinctUntilChanged()
    }.collectAsState(initial = null)
    val isCurrentAudio = playbackState != null
    val isPlayingThis = playbackState?.isPlaying == true

    var isEditingTitle by remember(block.id) { mutableStateOf(false) }
    var titleDraft by remember(block.id, block.title) { mutableStateOf(block.title) }
    var hadTitleFocus by remember { mutableStateOf(false) }
    var showVolumeSlider by remember { mutableStateOf(false) }
    var localVolume by remember(block.volume) { mutableFloatStateOf(block.volume) }

    LaunchedEffect(playbackState?.volume, isCurrentAudio) {
        if (isCurrentAudio) {
            playbackState?.let { localVolume = it.volume }
        }
    }

    val currentPosition = playbackState?.currentPositionMs ?: 0
    val duration = playbackState?.durationMs ?: 0

    fun formatTime(ms: Int): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val mins = totalSec / 60
        val secs = totalSec % 60
        return "%02d:%02d".format(mins, secs)
    }

    val isMediaValid = remember(effectiveUrl) {
        effectiveUrl.isBlank() || com.example.util.MediaStorageHelper.isMediaFileValid(context, effectiveUrl)
    }

    if (!isMediaValid && effectiveUrl.isNotBlank()) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Áudio não encontrado ou inacessível", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(effectiveUrl.substringAfterLast('/'), fontSize = 10.sp, color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f))
                }
                IconButton(onClick = { onReplace?.invoke() }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Substituir áudio", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Remover", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                }
            }
        }
        return
    }

    val accent = MaterialTheme.colorScheme.primary
    val isLiteMode = com.example.util.LocalCitraLiteMode.current
    val eqPulse = if (isPlayingThis && !isLiteMode) {
        val infiniteTransition = rememberInfiniteTransition(label = "audio_eq")
        infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(520, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "eq_pulse"
        ).value
    } else {
        1f
    }
    val waveformHeights = remember(block.url) {
        val seed = block.url.hashCode()
        List(26) { i ->
            val v = kotlin.math.abs((seed * (i + 7) * 31) % 100)
            0.28f + (v / 100f) * 0.72f
        }
    }

    val isDarkAudio = isAppDarkTheme()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isPlayingThis) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (isPlayingThis) accent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        tonalElevation = if (isPlayingThis) 4.dp else 1.dp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Top Track Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (isPlayingThis) accent else accent.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isPlayingThis) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.Bottom,
                                modifier = Modifier.height(14.dp)
                            ) {
                                listOf(eqPulse, 1.25f - eqPulse * 0.6f, eqPulse * 0.85f).forEach { h ->
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .fillMaxHeight(h.coerceIn(0.25f, 1f))
                                            .background(Color.White, RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = if (isDarkAudio) Color.White else accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (isEditingTitle) {
                        BasicTextField(
                            value = titleDraft,
                            onValueChange = { titleDraft = it },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    isEditingTitle = false
                                    hadTitleFocus = false
                                    val clean = titleDraft.trim()
                                    if (clean != block.title) onUpdate(block.copy(title = clean))
                                }
                            ),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(accent),
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) {
                                        hadTitleFocus = true
                                    } else if (hadTitleFocus) {
                                        hadTitleFocus = false
                                        isEditingTitle = false
                                        val clean = titleDraft.trim()
                                        if (clean != block.title) onUpdate(block.copy(title = clean))
                                    }
                                }
                                .testTag("audio_title_edit_input")
                        )
                        IconButton(
                            onClick = {
                                isEditingTitle = false
                                hadTitleFocus = false
                                val clean = titleDraft.trim()
                                if (clean != block.title) onUpdate(block.copy(title = clean))
                            },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = "Salvar título", tint = GreenAccent, modifier = Modifier.size(16.dp))
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    titleDraft = block.title
                                    isEditingTitle = true
                                }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = block.title.ifBlank { "Áudio importado" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDarkAudio) Color.White else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Editar título do áudio",
                                    tint = if (isDarkAudio) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Text(
                                text = if (isPlayingThis) "Reproduzindo agora" else "Áudio na nota",
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    isPlayingThis -> accent
                                    isDarkAudio -> Color.White.copy(alpha = 0.85f)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onReplace?.invoke() },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = "Substituir áudio",
                            tint = if (isDarkAudio) Color.White else accent,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            if (isCurrentAudio) {
                                NoteAudioPlaybackManager.stop()
                            }
                            onDelete()
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Remover",
                            tint = if (isDarkAudio) Color.White.copy(alpha = 0.88f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Modern Player Controls & Waveform Scrubber
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = accent,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            NoteAudioPlaybackManager.playOrPause(
                                context = context,
                                blockId = block.id,
                                url = effectiveUrl.ifBlank { block.url },
                                volume = localVolume,
                                isLoop = block.isLoop
                            )
                        }
                        .testTag("audio_play_pause_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlayingThis) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlayingThis) "Pausar" else "Reproduzir",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    val progressRatio = if (duration > 0) (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

                    // Interactive visual waveform bars (single unified scrubber)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        waveformHeights.forEachIndexed { idx, baseH ->
                            val barFraction = (idx + 1).toFloat() / waveformHeights.size.toFloat()
                            val active = progressRatio >= barFraction && progressRatio > 0f
                            val dynamicScale = if (isPlayingThis) {
                                (0.75f + 0.25f * if (idx % 2 == 0) eqPulse else (1.3f - eqPulse)).coerceIn(0.4f, 1f)
                            } else 1f
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable {
                                        if (duration > 0) {
                                            NoteAudioPlaybackManager.seekTo((barFraction * duration).toInt())
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.72f)
                                        .height((26f * baseH * dynamicScale).coerceIn(5f, 26f).dp)
                                        .background(
                                            color = if (active) {
                                                accent
                                            } else if (isDarkAudio) {
                                                Color.White.copy(alpha = 0.35f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                                            },
                                            shape = RoundedCornerShape(3.dp)
                                        )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${formatTime(currentPosition)} / ${if (duration > 0) formatTime(duration) else "--:--"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (isDarkAudio) Color.White.copy(alpha = 0.88f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (showVolumeSlider) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { showVolumeSlider = !showVolumeSlider }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = "Ajustar volume",
                                        tint = when {
                                            isDarkAudio -> Color.White
                                            showVolumeSlider -> accent
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "${(localVolume * 100).toInt()}%",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when {
                                            isDarkAudio -> Color.White
                                            showVolumeSlider -> accent
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = if (block.isLoop) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        val newLoop = !block.isLoop
                                        onUpdate(block.copy(isLoop = newLoop))
                                        if (isCurrentAudio) {
                                            NoteAudioPlaybackManager.setLoop(newLoop)
                                        }
                                    }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Repeat,
                                    contentDescription = "Repetir em loop",
                                    tint = when {
                                        isDarkAudio -> Color.White
                                        block.isLoop -> accent
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(5.dp).size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Volume Adjustment Slider Row
            AnimatedVisibility(visible = showVolumeSlider) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, start = 4.dp, end = 4.dp),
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
                        value = localVolume,
                        onValueChange = { newVol ->
                            localVolume = newVol
                            NoteAudioPlaybackManager.setVolume(newVol)
                        },
                        onValueChangeFinished = {
                            onUpdate(block.copy(volume = localVolume))
                        },
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f).height(20.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent
                        )
                    )
                    Text(
                        text = "${(localVolume * 100).toInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                }
            }
        }
    }
}

/**
 * Excel-style spreadsheet table with clean sharp grid lines, bold darker header row,
 * in-place editable cells, real-time sync with Markdown, and horizontal scrolling for wide tables.
 */
/**
 * Excel-style spreadsheet table with theme-matching subtle borders, lightly highlighted header,
 * adaptive column widths based on maximum content, automatic line wrapping without truncating,
 * and rich formatting inside cells (bold, italic, code, strikethrough, underline, highlight, LaTeX, chemistry).
 */
@Composable
fun ExcelTableEditor(
    block: TableBlock,
    isDarkBg: Boolean,
    onUpdate: (TableBlock) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    // Current theme matching colors
    val gridBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDarkBg) 0.35f else 0.45f)
    val headerBgColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDarkBg) 0.22f else 0.28f)
    val headerTextColor = MaterialTheme.colorScheme.onSurface
    val cellTextColor = MaterialTheme.colorScheme.onSurface

    // Adaptive column widths: adjusts automatically to the largest content in each column
    val colWidths = remember(block.headers, block.rows) {
        block.headers.indices.map { colIdx ->
            val hText = block.headers.getOrElse(colIdx) { "" }
            val cleanH = hText.replace(Regex("<[^>]+>|\\*\\*|\\*|~~|==|`|\\$|\\\\ce\\{|\\}"), "")
            val maxRowTextLen = block.rows.maxOfOrNull { r ->
                val cText = r.getOrElse(colIdx) { "" }
                cText.replace(Regex("<[^>]+>|\\*\\*|\\*|~~|==|`|\\$|\\\\ce\\{|\\}"), "").length
            } ?: 0
            val maxChars = maxOf(cleanH.length, maxRowTextLen)
            (maxChars * 8.5f + 32f).dp.coerceIn(68.dp, 260.dp)
        }
    }

    var activeCell by remember { mutableStateOf<Pair<Int, Int>?>(null) } // Pair(rowIdx, colIdx), -1 for header

    fun formatActiveCell(prefix: String, suffix: String) {
        val (r, c) = activeCell ?: return
        if (r == -1) {
            val oldVal = block.headers.getOrElse(c) { "" }
            val newVal = InlineMarkdownHelper.toggleOrWrap(oldVal, prefix, suffix)
            val newHeaders = block.headers.toMutableList().apply { set(c, newVal) }
            onUpdate(block.copy(headers = newHeaders))
        } else {
            val oldVal = block.rows.getOrNull(r)?.getOrNull(c) ?: ""
            val newVal = InlineMarkdownHelper.toggleOrWrap(oldVal, prefix, suffix)
            val newRows = block.rows.map { it.toMutableList() }.toMutableList()
            while (newRows.size <= r) newRows.add(MutableList(block.headers.size) { "" })
            while (newRows[r].size <= c) newRows[r].add("")
            newRows[r][c] = newVal
            onUpdate(block.copy(rows = newRows))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        // Excel Top Action Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.TableChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Tabela (${block.headers.size} cols × ${block.rows.size} lins)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Add Column
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.clickable {
                        val nextColNum = block.headers.size + 1
                        val newHeaders = block.headers + "Coluna $nextColNum"
                        val newRows = block.rows.map { it + "" }
                        onUpdate(block.copy(headers = newHeaders, rows = newRows))
                    }
                ) {
                    Text("+ Col", fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }

                // Add Row
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.clickable {
                        val newRow = List(block.headers.size) { "" }
                        onUpdate(block.copy(rows = block.rows + listOf(newRow)))
                    }
                ) {
                    Text("+ Linha", fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }

                // Remove Col (if > 1)
                if (block.headers.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.clickable {
                            val newHeaders = block.headers.dropLast(1)
                            val newRows = block.rows.map { it.dropLast(1) }
                            onUpdate(block.copy(headers = newHeaders, rows = newRows))
                        }
                    ) {
                        Text("- Col", fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }

                // Remove Row (if > 1)
                if (block.rows.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.clickable {
                            val newRows = block.rows.dropLast(1)
                            onUpdate(block.copy(rows = newRows))
                        }
                    ) {
                        Text("- Linha", fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }

                if (onDelete != null) {
                    val tableDeleteColor = if (isDarkBg) Color.White.copy(alpha = 0.85f) else Color.Gray
                    IconButton(onClick = onDelete, modifier = Modifier.size(20.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Remover Tabela", tint = tableDeleteColor, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        // Cell Quick Formatting Toolbar when a cell is actively focused
        if (activeCell != null) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Formatar:", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { formatActiveCell("**", "**") }
                    ) {
                        Text("B", fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { formatActiveCell("*", "*") }
                    ) {
                        Text("I", fontStyle = FontStyle.Italic, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { formatActiveCell("`", "`") }
                    ) {
                        Text("`C`", fontFamily = FontFamily.Monospace, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { formatActiveCell("~~", "~~") }
                    ) {
                        Text("S", textDecoration = TextDecoration.LineThrough, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { formatActiveCell("<u>", "</u>") }
                    ) {
                        Text("U", textDecoration = TextDecoration.Underline, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { formatActiveCell("==", "==") }
                    ) {
                        Text("🖍️", fontSize = 10.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { formatActiveCell("$", "$") }
                    ) {
                        Text("$ fx", fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { formatActiveCell("$\\ce{", "}$") }
                    ) {
                        Text("🧪 ce", fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { activeCell = null }
                    ) {
                        Text("Concluir", color = MaterialTheme.colorScheme.onPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
            }
        }

        // Harmonious Spreadsheet Grid with Adaptive Column Widths & Soft Borders
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, gridBorderColor, RoundedCornerShape(6.dp))
                .clip(RoundedCornerShape(6.dp))
                .horizontalScroll(rememberScrollState())
        ) {
            Column {
                // Header Row (Lightly highlighted header in current theme color)
                Row(
                    modifier = Modifier
                        .background(headerBgColor)
                        .border(width = 0.5.dp, color = gridBorderColor)
                ) {
                    block.headers.forEachIndexed { colIdx, header ->
                        val colW = colWidths.getOrElse(colIdx) { 110.dp }
                        val isEditingThisHeader = activeCell == Pair(-1, colIdx)

                        Box(
                            modifier = Modifier
                                .width(colW)
                                .defaultMinSize(minHeight = 38.dp)
                                .border(width = 0.5.dp, color = gridBorderColor)
                                .clickable { activeCell = Pair(-1, colIdx) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (isEditingThisHeader) {
                                BasicTextField(
                                    value = header,
                                    onValueChange = { newH ->
                                        val newHeaders = block.headers.toMutableList().apply { set(colIdx, newH) }
                                        onUpdate(block.copy(headers = newHeaders))
                                    },
                                    singleLine = false,
                                    maxLines = 8,
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Sentences,
                                        imeAction = ImeAction.Default
                                    ),
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = headerTextColor
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Text(
                                    text = InlineMarkdownHelper.parseInlineFormatting(
                                        header.ifBlank { "Coluna ${colIdx + 1}" },
                                        isDark = isDarkBg,
                                        linkColor = MaterialTheme.colorScheme.primary
                                    ),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = headerTextColor
                                    ),
                                    softWrap = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                // Data Rows (Harmonious alternating subtle background, adaptive column widths)
                block.rows.forEachIndexed { rowIdx, row ->
                    val rowBg = if (rowIdx % 2 == 0) {
                        Color.Transparent
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDarkBg) 0.15f else 0.25f)
                    }

                    Row(
                        modifier = Modifier
                            .background(rowBg)
                            .border(width = 0.5.dp, color = gridBorderColor)
                    ) {
                        val safeCells = if (row.size < block.headers.size) {
                            row + List(block.headers.size - row.size) { "" }
                        } else row

                        safeCells.take(block.headers.size).forEachIndexed { colIdx, cell ->
                            val colW = colWidths.getOrElse(colIdx) { 110.dp }
                            val isEditingThisCell = activeCell == Pair(rowIdx, colIdx)

                            Box(
                                modifier = Modifier
                                    .width(colW)
                                    .defaultMinSize(minHeight = 38.dp)
                                    .border(width = 0.5.dp, color = gridBorderColor)
                                    .clickable { activeCell = Pair(rowIdx, colIdx) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (isEditingThisCell) {
                                    BasicTextField(
                                        value = cell,
                                        onValueChange = { newCell ->
                                            val newRows = block.rows.map { it.toMutableList() }.toMutableList()
                                            while (newRows.size <= rowIdx) {
                                                newRows.add(MutableList(block.headers.size) { "" })
                                            }
                                            while (newRows[rowIdx].size <= colIdx) {
                                                newRows[rowIdx].add("")
                                            }
                                            newRows[rowIdx][colIdx] = newCell
                                            onUpdate(block.copy(rows = newRows))
                                        },
                                        singleLine = false,
                                        maxLines = 10,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Sentences,
                                            imeAction = ImeAction.Default
                                        ),
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 12.sp,
                                            color = cellTextColor
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    Text(
                                        text = InlineMarkdownHelper.parseInlineFormatting(
                                            cell.ifBlank { " " },
                                            isDark = isDarkBg,
                                            linkColor = MaterialTheme.colorScheme.primary
                                        ),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            color = cellTextColor
                                        ),
                                        softWrap = true,
                                        modifier = Modifier.fillMaxWidth()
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

