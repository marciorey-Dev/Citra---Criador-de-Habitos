package com.example.ui.screens.organization.notes

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.Note
import com.example.data.model.NoteDocumentType
import com.example.data.model.isDocxDocument
import com.example.data.model.isPdfDocument
import com.example.data.model.resolvedDocumentType
import com.example.ui.theme.*

/**
 * Palette options for colored paper notes based on Citra's theme colors.
 */
data class NoteColorOption(
    val key: String,
    val displayName: String,
    val primaryColor: Color,
    val lightBg: Color,
    val lightFlap: Color,
    val darkBg: Color,
    val darkFlap: Color
)

object PaperNotePalette {
    private val curatedOverrides = mapOf(
        "TANGERINA" to NoteColorOption(
            key = "TANGERINA",
            displayName = "Laranja Cítrico",
            primaryColor = Color(0xFFFF6F00),
            lightBg = Color(0xFFFEE8D3),
            lightFlap = Color(0xFFFCD3AF),
            darkBg = Color(0xFF5D3921),
            darkFlap = Color(0xFF7E4E2E)
        ),
        "AZUL_OCEANO" to NoteColorOption(
            key = "AZUL_OCEANO",
            displayName = "Azul Oceano",
            primaryColor = Color(0xFF1E88E5),
            lightBg = Color(0xFFDEEDFD),
            lightFlap = Color(0xFFC0DCFB),
            darkBg = Color(0xFF2C4A73),
            darkFlap = Color(0xFF3D659B)
        ),
        "VERDE_ESMERALDA" to NoteColorOption(
            key = "VERDE_ESMERALDA",
            displayName = "Verde Esmeralda",
            primaryColor = Color(0xFF2E7D32),
            lightBg = Color(0xFFDFF3E3),
            lightFlap = Color(0xFFC1E7C7),
            darkBg = Color(0xFF285437),
            darkFlap = Color(0xFF38754D)
        ),
        "ROXO_COSMICO" to NoteColorOption(
            key = "ROXO_COSMICO",
            displayName = "Roxo Cósmico",
            primaryColor = Color(0xFF7E57C2),
            lightBg = Color(0xFFEFE4FA),
            lightFlap = Color(0xFFDDCBF7),
            darkBg = Color(0xFF533B70),
            darkFlap = Color(0xFF72519B)
        ),
        "ROSA_CORAL" to NoteColorOption(
            key = "ROSA_CORAL",
            displayName = "Rosa Coral",
            primaryColor = Color(0xFFE91E63),
            lightBg = Color(0xFFFDE2EC),
            lightFlap = Color(0xFFFAC4D7),
            darkBg = Color(0xFF65334D),
            darkFlap = Color(0xFF8B476B)
        ),
        "AMBAR_DOURADO" to NoteColorOption(
            key = "AMBAR_DOURADO",
            displayName = "Âmbar Dourado",
            primaryColor = Color(0xFFD97706),
            lightBg = Color(0xFFFDF0CF),
            lightFlap = Color(0xFFFCE19E),
            darkBg = Color(0xFF5C4622),
            darkFlap = Color(0xFF806231)
        ),
        "VERDE_MENTA" to NoteColorOption(
            key = "VERDE_MENTA",
            displayName = "Verde Menta",
            primaryColor = Color(0xFF00897B),
            lightBg = Color(0xFFDCF5EE),
            lightFlap = Color(0xFFBBEADC),
            darkBg = Color(0xFF2B574F),
            darkFlap = Color(0xFF3B776C)
        ),
        "CARAMELO_AVELA" to NoteColorOption(
            key = "CARAMELO_AVELA",
            displayName = "Kraft Avelã",
            primaryColor = Color(0xFF8D6E63),
            lightBg = Color(0xFFEDE0D4),
            lightFlap = Color(0xFFDAC5B5),
            darkBg = Color(0xFF55433B),
            darkFlap = Color(0xFF755E53)
        ),
        "AZUL_CELESTE" to NoteColorOption(
            key = "AZUL_CELESTE",
            displayName = "Azul Celeste",
            primaryColor = Color(0xFF0288D1),
            lightBg = Color(0xFFDCF0FB),
            lightFlap = Color(0xFFB9E0F8),
            darkBg = Color(0xFF2A5070),
            darkFlap = Color(0xFF3B6F9B)
        ),
        "VERDE_LIMA" to NoteColorOption(
            key = "VERDE_LIMA",
            displayName = "Verde Lima",
            primaryColor = Color(0xFF689F38),
            lightBg = Color(0xFFEDF7D4),
            lightFlap = Color(0xFFD9EFA7),
            darkBg = Color(0xFF46592B),
            darkFlap = Color(0xFF627D3D)
        ),
        "FRAMBOESA_DOCE" to NoteColorOption(
            key = "FRAMBOESA_DOCE",
            displayName = "Framboesa Doce",
            primaryColor = Color(0xFFAD1457),
            lightBg = Color(0xFFFCE1F0),
            lightFlap = Color(0xFFFAC3E2),
            darkBg = Color(0xFF63304E),
            darkFlap = Color(0xFF8B446E)
        )
    )

    private fun defaultOption(appThemePrimary: Color = OrangePrimary) = NoteColorOption(
        key = "DEFAULT",
        displayName = "Padrão",
        primaryColor = appThemePrimary,
        lightBg = Color(0xFFF4ECE0),
        lightFlap = Color(0xFFDFD2BF),
        darkBg = Color(0xFF38332C),
        darkFlap = Color(0xFF4E473E)
    )

    private fun optionFromThemeAccent(accent: ThemeAccent): NoteColorOption {
        return curatedOverrides[accent.name] ?: NoteColorOption(
            key = accent.name,
            displayName = accent.displayName,
            primaryColor = accent.primary,
            lightBg = lerp(Color(0xFFFFFBF5), accent.primary, 0.14f),
            lightFlap = lerp(Color(0xFFFFFBF5), accent.primary, 0.28f),
            darkBg = lerp(Color(0xFF1E1C19), accent.primary, 0.28f),
            darkFlap = lerp(Color(0xFF1E1C19), accent.primary, 0.42f)
        )
    }

    val allOptions: List<NoteColorOption> by lazy {
        listOf(defaultOption()) + ThemeAccent.entries.map { optionFromThemeAccent(it) }
    }

    val primaryOptions: List<NoteColorOption> by lazy {
        val compactKeys = listOf(
            "TANGERINA", "AZUL_OCEANO", "VERDE_ESMERALDA", "ROXO_COSMICO",
            "ROSA_CORAL", "AMBAR_DOURADO", "VERDE_MENTA", "CARAMELO_AVELA",
            "AZUL_CELESTE", "VERDE_LIMA"
        )
        listOf(defaultOption()) + compactKeys.mapNotNull { key ->
            allOptions.firstOrNull { it.key == key }
        }
    }

    val options: List<NoteColorOption> get() = allOptions

    private val pdfDefaultOption = NoteColorOption(
        key = "PDF_RED_DEFAULT",
        displayName = "PDF Padrão",
        primaryColor = Color(0xFFDC2626),
        lightBg = Color(0xFFFEE2E2),
        lightFlap = Color(0xFFFCA5A5),
        darkBg = Color(0xFF4C1D24),
        darkFlap = Color(0xFF6E2932)
    )

    private val docxDefaultOption = NoteColorOption(
        key = "DOCX_BLUE_DEFAULT",
        displayName = "Word Padrão",
        primaryColor = Color(0xFF2563EB),
        lightBg = Color(0xFFDBEAFE),
        lightFlap = Color(0xFF93C5FD),
        darkBg = Color(0xFF1E325A),
        darkFlap = Color(0xFF2B467C)
    )

    private val epubDefaultOption = NoteColorOption(
        key = "EPUB_EMERALD_DEFAULT",
        displayName = "EPUB Padrão",
        primaryColor = Color(0xFF059669),
        lightBg = Color(0xFFD1FAE5),
        lightFlap = Color(0xFF6EE7B7),
        darkBg = Color(0xFF144234),
        darkFlap = Color(0xFF1D5E4A)
    )

    private val mobiDefaultOption = NoteColorOption(
        key = "MOBI_AMBER_DEFAULT",
        displayName = "MOBI Padrão",
        primaryColor = Color(0xFFD97706),
        lightBg = Color(0xFFFEF3C7),
        lightFlap = Color(0xFFFCD34D),
        darkBg = Color(0xFF4A3114),
        darkFlap = Color(0xFF68451C)
    )

    private val cbzDefaultOption = NoteColorOption(
        key = "CBZ_VIOLET_DEFAULT",
        displayName = "CBZ Padrão",
        primaryColor = Color(0xFF7C3AED),
        lightBg = Color(0xFFEDE9FE),
        lightFlap = Color(0xFFC4B5FD),
        darkBg = Color(0xFF34225E),
        darkFlap = Color(0xFF493083)
    )

    private val fb2DefaultOption = NoteColorOption(
        key = "FB2_CYAN_DEFAULT",
        displayName = "FB2 Padrão",
        primaryColor = Color(0xFF0891B2),
        lightBg = Color(0xFFCFFAFE),
        lightFlap = Color(0xFF67E8F9),
        darkBg = Color(0xFF143C4A),
        darkFlap = Color(0xFF1D5569)
    )

    fun findColorOption(key: String?, appThemePrimary: Color = OrangePrimary): NoteColorOption {
        if (key.isNullOrBlank() || key.equals("DEFAULT", ignoreCase = true)) {
            return defaultOption(appThemePrimary)
        }
        return allOptions.firstOrNull { it.key.equals(key, ignoreCase = true) }
            ?: allOptions.firstOrNull { it.displayName.equals(key, ignoreCase = true) }
            ?: defaultOption(appThemePrimary)
    }

    private fun resolveOptionColors(opt: NoteColorOption, isDark: Boolean, isPinned: Boolean): PaperNoteColors {
        val bg = if (isDark) opt.darkBg else opt.lightBg
        val flap = if (isDark) opt.darkFlap else opt.lightFlap
        val crease = opt.primaryColor.copy(alpha = if (isDark) 0.45f else 0.35f)
        val border = if (isPinned) {
            opt.primaryColor.copy(alpha = 0.65f)
        } else {
            if (isDark) {
                if (opt.key == "DEFAULT") opt.primaryColor.copy(alpha = 0.20f) else opt.primaryColor.copy(alpha = 0.25f)
            } else Color(0x18000000).compositeOver(opt.primaryColor.copy(alpha = 0.22f))
        }
        val onBg = if (isDark) DarkTextPrimary else Slate900
        val metaText = if (isDark) {
            lerp(Color(0xFFF8FAFC), opt.darkFlap, 0.14f).copy(alpha = 0.90f)
        } else {
            lerp(Slate900, opt.primaryColor, 0.16f).copy(alpha = 0.88f)
        }
        val mutedIcon = if (isDark) {
            lerp(Color(0xFFF1F5F9), opt.darkFlap, 0.18f).copy(alpha = 0.88f)
        } else {
            lerp(Slate900, opt.primaryColor, 0.18f).copy(alpha = 0.82f)
        }
        val badgeBg = opt.primaryColor.copy(alpha = if (isDark) 0.25f else 0.15f)
        val badgeFg = if (isDark) opt.primaryColor.copy(alpha = 0.95f) else opt.primaryColor

        return PaperNoteColors(
            background = bg,
            flapColor = flap,
            creaseColor = crease,
            borderColor = border,
            accentColor = opt.primaryColor,
            onBackgroundColor = onBg,
            metaTextColor = metaText,
            mutedIconColor = mutedIcon,
            badgeBg = badgeBg,
            badgeFg = badgeFg
        )
    }

    fun resolvePaperColors(
        noteColor: String?,
        isDark: Boolean,
        isPinned: Boolean,
        appThemePrimary: Color = OrangePrimary
    ): PaperNoteColors {
        return resolveOptionColors(findColorOption(noteColor, appThemePrimary), isDark, isPinned)
    }

    fun resolvePaperColors(
        note: Note,
        isDark: Boolean,
        appThemePrimary: Color = OrangePrimary
    ): PaperNoteColors {
        val useDocDefault = note.noteColor.isNullOrBlank() || note.noteColor.equals("DEFAULT", ignoreCase = true)
        val opt = if (useDocDefault) {
            when (note.resolvedDocumentType) {
                NoteDocumentType.PDF -> pdfDefaultOption
                NoteDocumentType.DOCX -> docxDefaultOption
                NoteDocumentType.EPUB -> epubDefaultOption
                NoteDocumentType.MOBI -> mobiDefaultOption
                NoteDocumentType.CBZ -> cbzDefaultOption
                NoteDocumentType.FB2 -> fb2DefaultOption
                NoteDocumentType.MARKDOWN -> defaultOption(appThemePrimary)
            }
        } else {
            findColorOption(note.noteColor, appThemePrimary)
        }
        return resolveOptionColors(opt, isDark, note.isPinned)
    }

    @Composable
    @ReadOnlyComposable
    fun resolvePaperColors(noteColor: String?, isPinned: Boolean): PaperNoteColors {
        return resolvePaperColors(noteColor, isAppDarkTheme(), isPinned, MaterialTheme.colorScheme.primary)
    }

    @Composable
    @ReadOnlyComposable
    fun resolvePaperColors(note: Note): PaperNoteColors {
        return resolvePaperColors(note, isAppDarkTheme(), MaterialTheme.colorScheme.primary)
    }
}

/**
 * Gentle ±1° left-right wobble animation for unselected note cards while multi-selection mode is active.
 * Selected cards stay completely static (0°).
 */
@Composable
fun rememberSelectionWobbleAngle(isSelectionMode: Boolean, isSelected: Boolean): Float {
    if (!isSelectionMode || isSelected || com.example.util.LocalCitraLiteMode.current) return 0f
    val infiniteTransition = rememberInfiniteTransition(label = "note_wobble")
    val angle by infiniteTransition.animateFloat(
        initialValue = -1.1f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 155, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wobble_deg"
    )
    return angle
}

data class PaperNoteColors(
    val background: Color,
    val flapColor: Color,
    val creaseColor: Color,
    val borderColor: Color,
    val accentColor: Color,
    val onBackgroundColor: Color,
    val metaTextColor: Color,
    val mutedIconColor: Color,
    val badgeBg: Color,
    val badgeFg: Color
)

/**
 * Shape that cuts the top-right corner diagonally to create a realistic folded paper edge.
 */
class FoldedCornerShape(
    private val cornerRadius: Dp = 14.dp,
    private val foldSize: Dp = 22.dp
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val r = with(density) { cornerRadius.toPx() }.coerceAtMost(size.minDimension / 4f)
        val f = with(density) { foldSize.toPx() }.coerceAtMost(size.minDimension / 2.5f)
        val w = size.width
        val h = size.height

        val path = Path().apply {
            moveTo(r, 0f)
            lineTo(w - f, 0f)
            lineTo(w, f)
            lineTo(w, h - r)
            quadraticTo(w, h, w - r, h)
            lineTo(r, h)
            quadraticTo(0f, h, 0f, h - r)
            lineTo(0f, r)
            quadraticTo(0f, 0f, r, 0f)
            close()
        }
        return Outline.Generic(path)
    }
}

/**
 * Realistic paper surface with a folded top-right corner, 3D shading, crease, and subtle texture.
 */
@Composable
fun PaperNoteSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    foldSize: Dp = 22.dp,
    paperColors: PaperNoteColors,
    isPinned: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val isLiteMode = com.example.util.LocalCitraLiteMode.current
    val shape = remember(cornerRadius, foldSize) { FoldedCornerShape(cornerRadius, foldSize) }
    val shadowShape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    Box(
        modifier = modifier
            .then(
                if (!isLiteMode) {
                    Modifier.shadow(
                        elevation = if (isPinned) 3.dp else 1.2.dp,
                        shape = shadowShape,
                        clip = false
                    )
                } else {
                    Modifier
                }
            )
            .border(
                width = if (isPinned) 1.5.dp else 1.dp,
                color = paperColors.borderColor,
                shape = shape
            )
            .background(color = paperColors.background, shape = shape)
            .clip(shape)
    ) {
        // Draw the folded paper flap in the top-right corner with 3D drop shadow
        Canvas(modifier = Modifier.matchParentSize()) {
            val f = foldSize.toPx()
            val w = size.width

            // Shadow under the flap for realistic depth
            val shadowPath = Path().apply {
                moveTo(w - f, 0f)
                lineTo(w, f)
                lineTo(w - f - 3f, f + 3f)
                close()
            }
            drawPath(shadowPath, color = Color.Black.copy(alpha = 0.08f))

            // The folded triangle flap
            val flapPath = Path().apply {
                moveTo(w - f, 0f)
                lineTo(w, f)
                lineTo(w - f, f)
                close()
            }
            drawPath(flapPath, color = paperColors.flapColor)

            // Crease line along diagonal
            drawLine(
                color = paperColors.creaseColor,
                start = Offset(w - f, 0f),
                end = Offset(w, f),
                strokeWidth = 1.8f
            )

            // Flap borders for crisp definition
            val flapBorderColor = Color.Black.copy(alpha = 0.09f)
            drawLine(
                color = flapBorderColor,
                start = Offset(w - f, 0f),
                end = Offset(w - f, f),
                strokeWidth = 1f
            )
            drawLine(
                color = flapBorderColor,
                start = Offset(w - f, f),
                end = Offset(w, f),
                strokeWidth = 1f
            )
        }

        // Card Content
        content()
    }
}

/**
 * Dialog for selecting note paper color inside FullScreenNoteEditor.
 */
@Composable
fun NoteColorPickerDialog(
    currentColorKey: String?,
    onDismiss: () -> Unit,
    onSelectColor: (String?) -> Unit
) {
    val isDark = isAppDarkTheme()
    val appThemePrimary = MaterialTheme.colorScheme.primary
    var showAllColors by remember(currentColorKey) {
        mutableStateOf(
            currentColorKey != null &&
                !currentColorKey.equals("DEFAULT", ignoreCase = true) &&
                PaperNotePalette.primaryOptions.none { it.key.equals(currentColorKey, ignoreCase = true) }
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "Cor da Nota",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", modifier = Modifier.size(18.dp))
                    }
                }

                // Color Swatches Grid (Pure colored circles, no text names)
                val displayedOptions = remember(showAllColors, appThemePrimary) {
                    val base = if (showAllColors) PaperNotePalette.allOptions else PaperNotePalette.primaryOptions
                    base.map { opt ->
                        if (opt.key == "DEFAULT") PaperNotePalette.findColorOption("DEFAULT", appThemePrimary) else opt
                    }
                }
                val gridCells: List<NoteColorOption?> = remember(displayedOptions, showAllColors) {
                    if (showAllColors) displayedOptions else displayedOptions + listOf<NoteColorOption?>(null)
                }
                val chunkedRows = remember(gridCells) { gridCells.chunked(4) }

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 310.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp)
                ) {
                    chunkedRows.forEach { rowCells ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowCells.forEach { opt ->
                                if (opt == null) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                                            .border(
                                                width = 1.5.dp,
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                                shape = CircleShape
                                            )
                                            .clickable { showAllColors = true }
                                            .testTag("note_color_expand_all_btn"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = "Mostrar todas as cores",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                } else {
                                    val isSelected = if (opt.key == "DEFAULT") {
                                        currentColorKey == null || currentColorKey.equals("DEFAULT", ignoreCase = true)
                                    } else {
                                        currentColorKey.equals(opt.key, ignoreCase = true)
                                    }
                                    val optBg = if (isDark) opt.darkBg else opt.lightBg

                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .background(optBg)
                                            .border(
                                                width = if (isSelected) 2.5.dp else 1.dp,
                                                color = if (isSelected) opt.primaryColor else opt.primaryColor.copy(alpha = 0.35f),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                onSelectColor(if (opt.key == "DEFAULT") null else opt.key)
                                                onDismiss()
                                            }
                                            .testTag("note_color_swatch_${opt.key}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .background(opt.primaryColor, CircleShape)
                                                .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Cor selecionada",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            repeat((4 - rowCells.size).coerceAtLeast(0)) {
                                Spacer(modifier = Modifier.size(50.dp))
                            }
                        }
                    }
                }

                // Restore Default Action
                if (currentColorKey != null && !currentColorKey.equals("DEFAULT", ignoreCase = true)) {
                    TextButton(
                        onClick = {
                            onSelectColor(null)
                            onDismiss()
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restaurar Cor Padrão")
                    }
                }
            }
        }
    }
}
