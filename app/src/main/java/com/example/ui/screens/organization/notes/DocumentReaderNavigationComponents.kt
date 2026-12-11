package com.example.ui.screens.organization.notes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.isAppDarkTheme
import kotlin.math.abs
import kotlin.math.roundToInt

data class DocumentHeadingItem(
    val id: String,
    val title: String,
    val level: Int = 1,
    val scrollFraction: Float = 0f,
    val pageIndex: Int = 0,
    val pageScrollOffsetPx: Int = 0,
    val charOffset: Int = 0
)

data class DocumentPageNavItem(
    val pageIndex: Int,
    val label: String,
    val subtitle: String? = null
)

data class NoteHeadingCandidate(
    val id: String,
    val title: String,
    val level: Int,
    val charOffset: Int
)

private val MD_HEADING_LINE_REGEX = Regex("^(#{1,6})\\s+(.+)$")
private val MD_SUMMARY_LINE_REGEX = Regex("<summary>(.*?)</summary>", RegexOption.IGNORE_CASE)
private val MD_LINK_REGEX = Regex("\\[([^\\]]+)]\\([^)]*\\)")
private val MD_HTML_TAG_REGEX = Regex("</?[^>]+>")

internal fun stripInlineMarkdownForNav(raw: String): String {
    return raw
        .replace(MD_LINK_REGEX, "$1")
        .replace(MD_HTML_TAG_REGEX, "")
        .replace("**", "")
        .replace("__", "")
        .replace("~~", "")
        .replace("==", "")
        .replace("`", "")
        .replace("*", "")
        .replace(Regex("\\s+"), " ")
        .trim()
}

/**
 * Extracts Markdown headings (# .. ######) and <summary> titles from note text,
 * ignoring fenced code blocks, with exact character offsets for scroll mapping.
 */
fun extractMarkdownHeadings(markdown: String): List<NoteHeadingCandidate> {
    if (markdown.isBlank()) return emptyList()
    val result = mutableListOf<NoteHeadingCandidate>()
    var inFencedCode = false
    var charCursor = 0
    var ordinal = 0

    val lines = markdown.split('\n')
    for (rawLine in lines) {
        val line = rawLine.trimEnd('\r')
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            inFencedCode = !inFencedCode
        } else if (!inFencedCode) {
            val headingMatch = MD_HEADING_LINE_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length.coerceIn(1, 5)
                val cleanTitle = stripInlineMarkdownForNav(headingMatch.groupValues[2])
                if (cleanTitle.isNotEmpty()) {
                    result.add(
                        NoteHeadingCandidate(
                            id = "note_h_${ordinal}_$charCursor",
                            title = cleanTitle,
                            level = level,
                            charOffset = charCursor
                        )
                    )
                    ordinal++
                }
            } else if (trimmed.startsWith("<details", ignoreCase = true) || trimmed.startsWith("<summary", ignoreCase = true)) {
                val summaryMatch = MD_SUMMARY_LINE_REGEX.find(trimmed)
                val summaryTitle = summaryMatch?.groupValues?.getOrNull(1)?.let(::stripInlineMarkdownForNav).orEmpty()
                if (summaryTitle.isNotEmpty()) {
                    result.add(
                        NoteHeadingCandidate(
                            id = "note_h_${ordinal}_$charCursor",
                            title = summaryTitle,
                            level = 3,
                            charOffset = charCursor
                        )
                    )
                    ordinal++
                }
            }
        }
        charCursor += rawLine.length + 1
    }
    return result
}

/**
 * Resolves which heading is currently aligned with [scrollFraction].
 * When dragging the quick-nav rail, highlights the specific heading only when the bar
 * is aligned near it (so intermediate headings stay at low opacity until reached, then jump to 100%).
 */
fun resolveActiveHeadingId(
    headings: List<DocumentHeadingItem>,
    scrollFraction: Float,
    isDragging: Boolean
): String? {
    if (headings.isEmpty()) return null
    val clamped = scrollFraction.coerceIn(0f, 1f)
    val closest = headings.minByOrNull { abs(it.scrollFraction - clamped) } ?: return null
    val dist = abs(closest.scrollFraction - clamped)
    if (isDragging) {
        val threshold = if (headings.size >= 8) 0.085f else 0.065f
        return if (dist <= threshold) closest.id else null
    }
    if (dist <= 0.035f) return closest.id
    return headings.lastOrNull { it.scrollFraction <= clamped + 0.025f }?.id
}

fun computeHeadingPreviewWindow(
    headings: List<DocumentHeadingItem>,
    targetFraction: Float,
    maxItems: Int = 8
): List<DocumentHeadingItem> {
    if (headings.size <= maxItems) return headings
    val clamped = targetFraction.coerceIn(0f, 1f)
    val focusIdx = headings.indices.minByOrNull { idx ->
        abs(headings[idx].scrollFraction - clamped)
    } ?: 0
    val half = maxItems / 2
    val start = (focusIdx - half).coerceIn(0, headings.size - maxItems)
    return headings.subList(start, start + maxItems)
}

fun computeLazyListScrollFraction(listState: LazyListState, totalItems: Int): Float {
    if (totalItems <= 0) return 0f
    val layoutInfo = listState.layoutInfo
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return 0f
    if (!listState.canScrollBackward) return 0f
    if (!listState.canScrollForward) return 1f

    if (totalItems == 1) {
        val item = visible.first()
        val maxOffset = (item.size - layoutInfo.viewportSize.height).coerceAtLeast(1)
        return ((-item.offset).toFloat() / maxOffset.toFloat()).coerceIn(0f, 1f)
    }

    val first = visible.first()
    val firstProgress = if (first.size > 0) (-first.offset).toFloat() / first.size.toFloat() else 0f
    val avgItemSize = visible.map { it.size }.average().toFloat().coerceAtLeast(1f)
    val viewportItems = (layoutInfo.viewportSize.height.toFloat() / avgItemSize).coerceAtLeast(0.4f)
    val maxScrollableItems = (totalItems.toFloat() - viewportItems).coerceAtLeast(1f)
    return ((first.index + firstProgress) / maxScrollableItems).coerceIn(0f, 1f)
}

suspend fun scrubLazyListToFraction(
    listState: LazyListState,
    totalItems: Int,
    fraction: Float
) {
    if (totalItems <= 0) return
    val clamped = fraction.coerceIn(0f, 1f)
    val layoutInfo = listState.layoutInfo
    val visible = layoutInfo.visibleItemsInfo
    if (totalItems == 1) {
        val itemSize = visible.firstOrNull()?.size ?: layoutInfo.viewportSize.height
        val maxOffset = (itemSize - layoutInfo.viewportSize.height).coerceAtLeast(0)
        listState.scrollToItem(0, (clamped * maxOffset).roundToInt())
        return
    }

    val avgItemSize = if (visible.isNotEmpty()) {
        visible.map { it.size }.average().toFloat().coerceAtLeast(1f)
    } else {
        (layoutInfo.viewportSize.height * 0.9f).coerceAtLeast(1f)
    }
    val viewportItems = (layoutInfo.viewportSize.height.toFloat() / avgItemSize).coerceAtLeast(0.4f)
    val maxScrollableItems = (totalItems.toFloat() - viewportItems).coerceAtLeast(1f)
    val targetExact = clamped * maxScrollableItems
    val targetIdx = targetExact.toInt().coerceIn(0, totalItems - 1)
    val inItemFraction = (targetExact - targetIdx).coerceIn(0f, 0.98f)
    val estOffset = (inItemFraction * avgItemSize).roundToInt().coerceAtLeast(0)
    listState.scrollToItem(targetIdx, estOffset)
}

/**
 * Compact "Páginas" and "Títulos" buttons placed before Zoom in non-note readers (PDF, DOCX, Ebook).
 * Each opens a scrollable DropdownMenu using surfaceContainerHigh — matching the 3-dots options menu.
 */
@Composable
fun DocumentPagesAndHeadingsMenus(
    pages: List<DocumentPageNavItem>,
    currentPageIndexZeroBased: Int,
    headings: List<DocumentHeadingItem>,
    activeHeadingId: String?,
    isLoadingHeadings: Boolean = false,
    onSelectPage: (Int) -> Unit,
    onSelectHeading: (DocumentHeadingItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var showPagesMenu by remember { mutableStateOf(false) }
    var showTitlesMenu by remember { mutableStateOf(false) }
    val isDarkMenu = isAppDarkTheme()

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Pages selector button + DropdownMenu
        Box {
            Surface(
                shape = CircleShape,
                color = when {
                    showPagesMenu && isDarkMenu -> MaterialTheme.colorScheme.primary
                    showPagesMenu -> MaterialTheme.colorScheme.primaryContainer
                    isDarkMenu -> Color.White.copy(alpha = 0.14f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(enabled = pages.isNotEmpty()) {
                        showTitlesMenu = false
                        showPagesMenu = true
                    }
                    .testTag("reader_pages_menu_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoStories,
                        contentDescription = "Selecionar página",
                        tint = when {
                            isDarkMenu -> Color.White
                            showPagesMenu -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Páginas",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            isDarkMenu -> Color.White
                            showPagesMenu -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = when {
                            isDarkMenu -> Color.White
                            showPagesMenu -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            DropdownMenu(
                expanded = showPagesMenu,
                onDismissRequest = { showPagesMenu = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                val pagesListState = rememberLazyListState()
                LaunchedEffect(showPagesMenu) {
                    if (showPagesMenu && pages.isNotEmpty()) {
                        val target = currentPageIndexZeroBased.coerceIn(0, pages.lastIndex)
                        pagesListState.scrollToItem((target - 2).coerceAtLeast(0))
                    }
                }

                Row(
                    modifier = Modifier
                        .width(238.dp)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Ir para página",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${pages.size} pág.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(bottom = 4.dp))

                val menuListHeight = (pages.size * 64).coerceIn(68, 320).dp
                LazyColumn(
                    state = pagesListState,
                    modifier = Modifier
                        .width(238.dp)
                        .height(menuListHeight)
                        .testTag("reader_pages_dropdown_list")
                ) {
                    itemsIndexed(pages, key = { _, item -> item.pageIndex }) { _, pageItem ->
                        val isCurrent = pageItem.pageIndex == currentPageIndexZeroBased
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showPagesMenu = false
                                    onSelectPage(pageItem.pageIndex)
                                }
                                .background(
                                    if (isCurrent) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("reader_page_row_${pageItem.pageIndex}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = pageItem.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!pageItem.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = pageItem.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isDarkMenu) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isCurrent) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Página atual",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Titles / Chapters selector button + DropdownMenu
        Box {
            Surface(
                shape = CircleShape,
                color = when {
                    showTitlesMenu && isDarkMenu -> MaterialTheme.colorScheme.primary
                    showTitlesMenu -> MaterialTheme.colorScheme.primaryContainer
                    isDarkMenu -> Color.White.copy(alpha = 0.14f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        showPagesMenu = false
                        showTitlesMenu = true
                    }
                    .testTag("reader_titles_menu_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Toc,
                        contentDescription = "Títulos e capítulos",
                        tint = when {
                            isDarkMenu -> Color.White
                            showTitlesMenu -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Títulos",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            isDarkMenu -> Color.White
                            showTitlesMenu -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = when {
                            isDarkMenu -> Color.White
                            showTitlesMenu -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            DropdownMenu(
                expanded = showTitlesMenu,
                onDismissRequest = { showTitlesMenu = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                val titlesListState = rememberLazyListState()
                LaunchedEffect(showTitlesMenu, activeHeadingId) {
                    if (showTitlesMenu && headings.isNotEmpty()) {
                        val activeIdx = headings.indexOfFirst { it.id == activeHeadingId }.coerceAtLeast(0)
                        titlesListState.scrollToItem((activeIdx - 2).coerceAtLeast(0))
                    }
                }

                Row(
                    modifier = Modifier
                        .width(268.dp)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Títulos e capítulos",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (headings.isNotEmpty()) {
                        Text(
                            text = "${headings.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(bottom = 4.dp))

                when {
                    isLoadingHeadings -> {
                        Row(
                            modifier = Modifier
                                .width(268.dp)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(
                                text = "Identificando capítulos e títulos...",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isDarkMenu) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    headings.isEmpty() -> {
                        Text(
                            text = "Nenhum título ou capítulo detectado neste documento.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isDarkMenu) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .width(268.dp)
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }
                    else -> {
                        val menuListHeight = (headings.size * 62).coerceIn(68, 330).dp
                        val activeRowBg = highContrastActiveContainerColor(
                            primary = MaterialTheme.colorScheme.primary,
                            primaryContainer = MaterialTheme.colorScheme.primaryContainer,
                            isDark = isDarkMenu
                        )
                        LazyColumn(
                            state = titlesListState,
                            modifier = Modifier
                                .width(268.dp)
                                .height(menuListHeight)
                                .testTag("reader_titles_dropdown_list")
                        ) {
                            itemsIndexed(headings, key = { _, item -> item.id }) { idx, heading ->
                                val isActive = heading.id == activeHeadingId
                                val indentDp = ((heading.level - 1).coerceIn(0, 3) * 10).dp
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showTitlesMenu = false
                                            onSelectHeading(heading)
                                        }
                                        .background(
                                            if (isActive) {
                                                activeRowBg
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            }
                                        )
                                        .padding(
                                            start = 14.dp + indentDp,
                                            end = 12.dp,
                                            top = 10.dp,
                                            bottom = 10.dp
                                        )
                                        .testTag("reader_title_row_$idx"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (heading.level <= 1) 7.dp else 5.dp)
                                            .background(
                                                color = when {
                                                    isActive -> Color.White
                                                    isDarkMenu -> Color.White.copy(alpha = 0.7f)
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                },
                                                shape = CircleShape
                                            )
                                    )
                                    Text(
                                        text = heading.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isActive || heading.level == 1) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isActive || isDarkMenu) {
                                            Color.White
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = when {
                                            isActive -> Color.White.copy(alpha = 0.22f)
                                            isDarkMenu -> Color.White.copy(alpha = 0.14f)
                                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                        }
                                    ) {
                                        Text(
                                            text = "Pág. ${heading.pageIndex + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 10.sp,
                                            color = if (isActive || isDarkMenu) {
                                                Color.White
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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
}

private fun highContrastActiveContainerColor(
    primary: Color,
    primaryContainer: Color,
    isDark: Boolean
): Color {
    val base = if (isDark) primaryContainer else primary
    return if (base.luminance() > 0.34f) {
        Color(
            red = base.red * 0.62f,
            green = base.green * 0.62f,
            blue = base.blue * 0.62f,
            alpha = 1f
        )
    } else {
        base
    }
}

internal fun formatCompactQuickNavIndicator(
    pageStatusLabel: String?,
    headings: List<DocumentHeadingItem>,
    activeHeadingId: String?,
    scrollFraction: Float
): String {
    val cleanPage = pageStatusLabel?.trim().orEmpty()
    if (cleanPage.isNotBlank()) {
        val nums = Regex("\\d+").findAll(cleanPage).map { it.value }.toList()
        if (nums.size >= 2) return "${nums[0]}/${nums[1]}"
        if (nums.size == 1) return "P.${nums[0]}"
    }
    if (headings.isNotEmpty()) {
        val idx = headings.indexOfFirst { it.id == activeHeadingId }.let { if (it >= 0) it + 1 else 1 }
        return "$idx/${headings.size}"
    }
    return "${(scrollFraction.coerceIn(0f, 1f) * 100).roundToInt()}%"
}

/**
 * Right-edge quick-navigation rail for all reading formats (Notes, PDF, DOCX, Ebooks).
 * Displays heading markers along the vertical track; while dragging down or scrolling,
 * shows a translucent title preview list where surrounding titles sit at low opacity (~0.38)
 * and the active/aligned title illuminates to 100% opacity.
 */
@Composable
fun DocumentQuickNavRail(
    headings: List<DocumentHeadingItem>,
    currentScrollFraction: Float,
    activeHeadingId: String?,
    pageStatusLabel: String? = null,
    isVisible: Boolean = true,
    onScrubToFraction: (Float) -> Unit,
    onSelectHeading: (DocumentHeadingItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isVisible) return

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(currentScrollFraction.coerceIn(0f, 1f)) }
    var isExpanded by remember { mutableStateOf(false) }
    var previewCardHeightPx by remember { mutableIntStateOf(0) }
    var collapsedBadgeHeightPx by remember { mutableIntStateOf(0) }

    val effectiveFraction = if (isDragging) dragFraction else currentScrollFraction.coerceIn(0f, 1f)

    val highlightedHeadingId = remember(headings, effectiveFraction, activeHeadingId, isDragging) {
        if (isDragging) {
            resolveActiveHeadingId(headings, effectiveFraction, isDragging = true)
        } else {
            activeHeadingId ?: resolveActiveHeadingId(headings, effectiveFraction, isDragging = false)
        }
    }

    val compactIndicatorText = remember(pageStatusLabel, headings, highlightedHeadingId, effectiveFraction) {
        formatCompactQuickNavIndicator(
            pageStatusLabel = pageStatusLabel,
            headings = headings,
            activeHeadingId = highlightedHeadingId,
            scrollFraction = effectiveFraction
        )
    }

    val density = LocalDensity.current
    val thumbHeightDp = 42.dp
    val thumbWidthDp by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 5.dp,
        animationSpec = tween(140),
        label = "quick_nav_thumb_w"
    )
    val railIdleAlpha by animateFloatAsState(
        targetValue = if (isExpanded || isDragging) 1f else 0.65f,
        animationSpec = tween(220),
        label = "quick_nav_rail_alpha"
    )
    val isDarkTheme = isAppDarkTheme()
    val activeItemBg = highContrastActiveContainerColor(
        primary = MaterialTheme.colorScheme.primary,
        primaryContainer = MaterialTheme.colorScheme.primaryContainer,
        isDark = isDarkTheme
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(min = 28.dp, max = 284.dp)
    ) {
        val totalHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
        val usableTrackPx = (totalHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val thumbTopPx = (effectiveFraction * usableTrackPx).coerceIn(0f, usableTrackPx)

        // Collapsed compact indicator icon showing topic number, page number, or % without obstructing reading
        AnimatedVisibility(
            visible = !isExpanded,
            enter = fadeIn(tween(140)) + slideInHorizontally(tween(150)) { it / 3 },
            exit = fadeOut(tween(120)) + slideOutHorizontally(tween(120)) { it / 3 },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 18.dp)
                .offset {
                    val anchorCenter = thumbTopPx + (thumbHeightPx / 2f)
                    val badgeH = collapsedBadgeHeightPx.toFloat()
                    val maxBadgeY = (totalHeightPx - badgeH).coerceAtLeast(0f)
                    val targetY = (anchorCenter - (badgeH / 2f)).coerceIn(0f, maxBadgeY)
                    IntOffset(0, targetY.roundToInt())
                }
        ) {
            Surface(
                onClick = { isExpanded = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f),
                tonalElevation = 4.dp,
                shadowElevation = 4.dp,
                border = BorderStroke(
                    1.dp,
                    if (isDarkTheme) Color.White.copy(alpha = 0.35f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                ),
                modifier = Modifier
                    .defaultMinSize(minWidth = 44.dp, minHeight = 32.dp)
                    .onSizeChanged { collapsedBadgeHeightPx = it.height }
                    .testTag("quick_nav_collapsed_icon")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Toc,
                        contentDescription = "Abrir indicador de páginas e tópicos",
                        tint = if (isDarkTheme) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = compactIndicatorText,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDarkTheme) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("quick_nav_collapsed_label")
                    )
                }
            }
        }

        // Expanded floating navigation menu with collapse button & white-text active chapter contrast
        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(tween(150)) + slideInHorizontally(tween(170)) { it / 4 },
            exit = fadeOut(tween(180)) + slideOutHorizontally(tween(170)) { it / 4 },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 30.dp)
                .offset {
                    val anchorCenter = thumbTopPx + (thumbHeightPx / 2f)
                    val cardH = previewCardHeightPx.toFloat()
                    val maxCardY = (totalHeightPx - cardH).coerceAtLeast(0f)
                    val targetY = (anchorCenter - (cardH / 2f)).coerceIn(0f, maxCardY)
                    IntOffset(0, targetY.roundToInt())
                }
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier
                    .widthIn(min = 176.dp, max = 248.dp)
                    .onSizeChanged { previewCardHeightPx = it.height }
                    .testTag("quick_nav_title_preview_card")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pageStatusLabel?.takeIf { it.isNotBlank() }
                                    ?: if (headings.isNotEmpty()) "Tópicos (${headings.size})" else "Navegação",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isDarkTheme) Color.White else MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${(effectiveFraction * 100).roundToInt()}% concluído",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = if (isDarkTheme) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                        Surface(
                            onClick = { isExpanded = false },
                            shape = CircleShape,
                            color = if (isDarkTheme) Color.White.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 34.dp, minHeight = 32.dp)
                                .testTag("quick_nav_collapse_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Recolher",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isDarkTheme) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Recolher indicador",
                                    tint = if (isDarkTheme) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    if (headings.isNotEmpty()) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 2.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            headings.forEachIndexed { idx, heading ->
                                val isActiveTitle = heading.id == highlightedHeadingId
                                val indentDp = ((heading.level - 1).coerceIn(0, 3) * 7).dp

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .then(
                                            if (isActiveTitle) {
                                                Modifier.background(activeItemBg)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable {
                                            onSelectHeading(heading)
                                        }
                                        .padding(
                                            start = 6.dp + indentDp,
                                            end = 6.dp,
                                            top = 5.dp,
                                            bottom = 5.dp
                                        )
                                        .testTag("quick_nav_preview_item_$idx")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (isActiveTitle) 6.dp else 4.dp)
                                            .background(
                                                color = when {
                                                    isActiveTitle -> Color.White
                                                    isDarkTheme -> Color.White.copy(alpha = 0.75f)
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                                },
                                                shape = CircleShape
                                            )
                                    )
                                    Text(
                                        text = heading.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = if (isActiveTitle) 12.sp else 11.sp,
                                        fontWeight = if (isActiveTitle) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isActiveTitle || isDarkTheme) {
                                            Color.White
                                        } else {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right-edge vertical track, heading ticks, and draggable thumb
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(28.dp)
                .fillMaxHeight()
                .graphicsLayer { alpha = railIdleAlpha }
                .pointerInput(totalHeightPx, headings) {
                    awaitEachGesture {
                        val down = awaitFirstDown(pass = PointerEventPass.Initial, requireUnconsumed = false)
                        down.consume()
                        isDragging = true
                        val initialFrac = (down.position.y / totalHeightPx).coerceIn(0f, 1f)
                        dragFraction = initialFrac
                        onScrubToFraction(initialFrac)

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            change.consume()
                            val nextFrac = (change.position.y / totalHeightPx).coerceIn(0f, 1f)
                            if (abs(nextFrac - dragFraction) > 0.001f) {
                                dragFraction = nextFrac
                                onScrubToFraction(nextFrac)
                            }
                        }
                        isDragging = false
                    }
                }
                .testTag("quick_nav_rail_track")
        ) {
            // Track line
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f),
                        CircleShape
                    )
            )

            // Heading position ticks on track
            headings.forEach { h ->
                val isTickActive = h.id == highlightedHeadingId
                val tickY = (h.scrollFraction.coerceIn(0f, 1f) * usableTrackPx + thumbHeightPx / 2f).roundToInt()
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(0, tickY) }
                        .padding(end = 4.dp)
                        .width(if (isTickActive) 10.dp else 7.dp)
                        .height(2.5.dp)
                        .background(
                            color = if (isTickActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            },
                            shape = CircleShape
                        )
                )
            }

            // Draggable Thumb
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = if (isDragging) 4.dp else 1.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, thumbTopPx.roundToInt()) }
                    .padding(end = 4.dp)
                    .width(thumbWidthDp)
                    .height(thumbHeightDp)
                    .testTag("quick_nav_rail_thumb")
            ) {}
        }
    }
}
