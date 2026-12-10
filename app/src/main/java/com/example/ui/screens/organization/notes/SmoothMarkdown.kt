package com.example.ui.screens.organization.notes

import java.util.UUID

sealed interface VisualBlock {
    val id: String
}

data class HeadingBlock(
    override val id: String = UUID.randomUUID().toString(),
    val level: Int = 1, // 1 to 5
    val text: String = ""
) : VisualBlock

data class TextBlock(
    override val id: String = UUID.randomUUID().toString(),
    val text: String = ""
) : VisualBlock

data class ChecklistBlock(
    override val id: String = UUID.randomUUID().toString(),
    val isChecked: Boolean = false,
    val text: String = ""
) : VisualBlock

data class BulletBlock(
    override val id: String = UUID.randomUUID().toString(),
    val text: String = ""
) : VisualBlock

data class NumberedBlock(
    override val id: String = UUID.randomUUID().toString(),
    val marker: String = "1.",
    val text: String = ""
) : VisualBlock

data class TableBlock(
    override val id: String = UUID.randomUUID().toString(),
    val headers: List<String> = listOf("Item", "Status"),
    val rows: List<List<String>> = listOf(listOf("Exemplo", "Concluído"))
) : VisualBlock

data class QuoteBlock(
    override val id: String = UUID.randomUUID().toString(),
    val text: String = ""
) : VisualBlock

data class CodeBlock(
    override val id: String = UUID.randomUUID().toString(),
    val code: String = "",
    val language: String = "kotlin"
) : VisualBlock

data class MathBlock(
    override val id: String = UUID.randomUUID().toString(),
    val formula: String = "E = mc^2"
) : VisualBlock

data class DividerBlock(
    override val id: String = UUID.randomUUID().toString()
) : VisualBlock

data class PageBreakBlock(
    override val id: String = UUID.randomUUID().toString()
) : VisualBlock

data class ImageBlock(
    override val id: String = UUID.randomUUID().toString(),
    val alt: String = "",
    val url: String = "",
    val widthPercent: Int = 100, // 25, 50, 75, 100
    val alignment: String = "center", // "left", "center", "right"
    val sideText: String = "" // text next to image when 25%, 50%, or 75%
) : VisualBlock

data class AudioBlock(
    val title: String = "Áudio Gravado/Importado",
    val url: String = "",
    val volume: Float = 1.0f,
    val isLoop: Boolean = false,
    override val id: String = if (url.isNotBlank()) "audio_${url.hashCode()}" else UUID.randomUUID().toString()
) : VisualBlock

data class CalloutBlock(
    override val id: String = UUID.randomUUID().toString(),
    val type: String = "info", // "info", "tip", "warning", "important"
    val text: String = ""
) : VisualBlock

data class ToggleBlock(
    override val id: String = UUID.randomUUID().toString(),
    val title: String = "Resumo / Tópico Recolhível",
    val content: String = "",
    val isExpanded: Boolean = true
) : VisualBlock

object SmoothMarkdownConverter {

    private val AUDIO_LINE_REGEX = Regex("^!?\\[audio:([^\\]\\n]*)\\]\\(([^)\\n]*)\\)$")
    private val IMAGE_LINE_REGEX = Regex("^!\\[([^\\]\\n]*)\\]\\(([^)\\n]*)\\)$")
    private val IMAGE_BARE_LINE_REGEX = Regex("^!\\[(?!audio:)([^\\]\\n]*)\\]\\s*([^(\\s][^\\n]*)$")
    private val IMAGE_INLINE_REGEX = Regex("!\\[(?!audio:)([^\\]\\n]*)\\](?:\\(([^)\\n]+)\\)|\\s*((?:https?://|file://|content://|data:image/|/|<[^>]+>)[^\\s)\\n]*))")
    private val NUMBERED_LINE_REGEX = Regex("^(\\d+\\.|[IVXLCDM]+\\.|[a-z]\\))\\s+(.*)$")
    private val TABLE_DELIMITER_REGEX = Regex("^-+$")

    private fun normalizeImageTargetUrl(rawTarget: String): String {
        val trimmed = rawTarget.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("<") && trimmed.contains(">")) {
            return trimmed.substringAfter("<").substringBefore(">").trim()
        }
        val titleMatch = Regex("^(\\S+)\\s+\"[^\"]*\"\\s*$").find(trimmed)
        if (titleMatch != null) {
            return titleMatch.groupValues[1].trim()
        }
        return trimmed
    }

    private fun parseImageMetaAndUrl(rawAlt: String, rawTarget: String): ImageBlock {
        val parts = rawAlt.split("|")
        var alt = ""
        var width = 100
        var align = "center"
        var side = ""
        for (rawPart in parts) {
            val part = rawPart.trim()
            when {
                part.endsWith("%") -> width = part.removeSuffix("%").toIntOrNull() ?: 100
                (part.toIntOrNull() in 1..100) -> width = part.toInt()
                part.equals("left", ignoreCase = true) || part.equals("right", ignoreCase = true) || part.equals("center", ignoreCase = true) -> align = part.lowercase()
                rawPart.startsWith("side:") || part.startsWith("side:") -> {
                    val rawSide = if (rawPart.startsWith("side:")) rawPart.removePrefix("side:") else part.removePrefix("side:")
                    side = rawSide.replace("<br>", "\n").replace("<br/>", "\n").replace("<br />", "\n").replace("&#124;", "|")
                }
                else -> alt = part
            }
        }
        return ImageBlock(
            alt = alt,
            url = normalizeImageTargetUrl(rawTarget),
            widthPercent = width.coerceIn(25, 100),
            alignment = align,
            sideText = side
        )
    }

    /**
     * Parses standard Markdown into smooth, user-friendly VisualBlocks
     * (Hiding raw syntax like ###, |---| etc.)
     */
    fun markdownToBlocks(content: String): List<VisualBlock> {
        if (content.isEmpty()) {
            return listOf(TextBlock(text = ""))
        }

        return try {
            val blocks = mutableListOf<VisualBlock>()
            val lines = content.lines()
            var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            when {
                // Code block (``` ... ```)
                trimmed.startsWith("```") -> {
                    val lang = trimmed.removePrefix("```").trim()
                    val codeLines = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        codeLines.add(lines[i])
                        i++
                    }
                    if (i < lines.size) i++ // skip closing ```
                    blocks.add(CodeBlock(code = codeLines.joinToString("\n"), language = if (lang.isBlank()) "kotlin" else lang))
                    continue
                }

                // Math block ($$ ... $$, \[ ... \], \begin{...}...\end{...}, or standalone LaTeX command line)
                trimmed.startsWith("$$") -> {
                    val mathLines = mutableListOf<String>()
                    if (trimmed.endsWith("$$") && trimmed.length > 2) {
                        mathLines.add(trimmed.removePrefix("$$").removeSuffix("$$").trim())
                        i++
                    } else {
                        val firstPart = trimmed.removePrefix("$$").trim()
                        if (firstPart.isNotEmpty()) mathLines.add(firstPart)
                        i++
                        while (i < lines.size && !lines[i].trim().endsWith("$$")) {
                            mathLines.add(lines[i])
                            i++
                        }
                        if (i < lines.size) {
                            val lastPart = lines[i].trim().removeSuffix("$$").trim()
                            if (lastPart.isNotEmpty()) mathLines.add(lastPart)
                            i++
                        }
                    }
                    blocks.add(MathBlock(formula = mathLines.joinToString("\n").trim()))
                    continue
                }

                trimmed.startsWith("\\[") -> {
                    val mathLines = mutableListOf<String>()
                    if (trimmed.endsWith("\\]") && trimmed.length > 4) {
                        mathLines.add(trimmed.removePrefix("\\[").removeSuffix("\\]").trim())
                        i++
                    } else {
                        val firstPart = trimmed.removePrefix("\\[").trim()
                        if (firstPart.isNotEmpty()) mathLines.add(firstPart)
                        i++
                        while (i < lines.size && !lines[i].trim().endsWith("\\]")) {
                            mathLines.add(lines[i])
                            i++
                        }
                        if (i < lines.size) {
                            val lastPart = lines[i].trim().removeSuffix("\\]").trim()
                            if (lastPart.isNotEmpty()) mathLines.add(lastPart)
                            i++
                        }
                    }
                    blocks.add(MathBlock(formula = mathLines.joinToString("\n").trim()))
                    continue
                }

                com.example.util.LatexFormulaRenderer.isBeginEnvironmentLine(trimmed) -> {
                    val envName = com.example.util.LatexFormulaRenderer.extractEnvironmentName(trimmed)
                    val envLines = mutableListOf(line)
                    if (!com.example.util.LatexFormulaRenderer.isEndEnvironmentLine(trimmed, envName)) {
                        var envDepth = Regex("\\\\begin\\s*\\{").findAll(trimmed).count() -
                            Regex("\\\\end\\s*\\{").findAll(trimmed).count()
                        i++
                        while (i < lines.size && envDepth > 0) {
                            val nextLine = lines[i]
                            envLines.add(nextLine)
                            envDepth += Regex("\\\\begin\\s*\\{").findAll(nextLine).count()
                            envDepth -= Regex("\\\\end\\s*\\{").findAll(nextLine).count()
                            i++
                        }
                    } else {
                        i++
                    }
                    blocks.add(MathBlock(formula = envLines.joinToString("\n").trim()))
                    continue
                }

                com.example.util.LatexFormulaRenderer.isLatexLine(trimmed) -> {
                    blocks.add(MathBlock(formula = com.example.util.LatexFormulaRenderer.unwrapDelimiters(trimmed)))
                    i++
                    continue
                }

                // Table (| Col 1 | Col 2 |)
                trimmed.startsWith("|") && trimmed.endsWith("|") && trimmed.count { it == '|' } >= 2 -> {
                    val tableLines = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith("|") && lines[i].trim().endsWith("|")) {
                        tableLines.add(lines[i].trim())
                        i++
                    }
                    val parsed = parseTableLines(tableLines)
                    if (parsed != null) {
                        blocks.add(parsed)
                    }
                    continue
                }

                // Ignore/hide finance & habit-journal markers so they do not pollute the UI
                trimmed.startsWith("<!-- citra:fin:") ||
                    trimmed.startsWith("<!--citra:fin:") ||
                    trimmed.startsWith("<!-- citra:habit-journal:") ||
                    trimmed.startsWith("<!--citra:habit-journal:") -> {
                    i++
                    continue
                }

                // Page break (<!-- pagebreak --> or \pagebreak or <!-- citra:pagebreak -->)
                trimmed == "<!-- pagebreak -->" || trimmed == "<!-- citra:pagebreak -->" || trimmed.equals("\\pagebreak", ignoreCase = true) || trimmed.equals("<div class=\"page-break\"></div>", ignoreCase = true) -> {
                    blocks.add(PageBreakBlock())
                    i++
                    continue
                }

                // Divider (--- or ***)
                trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                    blocks.add(DividerBlock())
                    i++
                    continue
                }

                // Audio (![audio:title|vol:..|loop](url) or [audio:...](url))
                AUDIO_LINE_REGEX.matches(trimmed) -> {
                    val match = AUDIO_LINE_REGEX.find(trimmed)
                    if (match != null) {
                        val rawTitle = match.groupValues[1]
                        val parts = rawTitle.split("|").map { it.trim() }
                        val title = parts.getOrNull(0) ?: "Áudio"
                        var volume = 1.0f
                        var isLoop = false
                        for (p in parts.drop(1)) {
                            when {
                                p.startsWith("vol:") -> volume = (p.removePrefix("vol:").toFloatOrNull() ?: 100f) / 100f
                                p == "loop" -> isLoop = true
                            }
                        }
                        blocks.add(AudioBlock(title = title, url = match.groupValues[2], volume = volume.coerceIn(0f, 1f), isLoop = isLoop))
                    }
                    i++
                    continue
                }

                // Image (![alt|width|align|side:text](url) or ![alt]url)
                IMAGE_LINE_REGEX.matches(trimmed) -> {
                    val match = IMAGE_LINE_REGEX.find(trimmed)
                    if (match != null) {
                        blocks.add(parseImageMetaAndUrl(match.groupValues[1], match.groupValues[2]))
                    }
                    i++
                    continue
                }

                IMAGE_BARE_LINE_REGEX.matches(trimmed) -> {
                    val match = IMAGE_BARE_LINE_REGEX.find(trimmed)
                    if (match != null) {
                        blocks.add(parseImageMetaAndUrl(match.groupValues[1], match.groupValues[2]))
                    }
                    i++
                    continue
                }

                // Callouts (> [!INFO], > [!TIP], > [!WARNING], > [!IMPORTANT], > [!NOTE])
                trimmed.startsWith("> [!") -> {
                    val endBracket = trimmed.indexOf("]")
                    if (endBracket != -1) {
                        val typeName = trimmed.substring(4, endBracket).lowercase()
                        val type = when (typeName) {
                            "tip" -> "tip"
                            "warning" -> "warning"
                            "important", "danger" -> "important"
                            else -> "info"
                        }
                        val text = trimmed.substring(endBracket + 1).trim()
                        blocks.add(CalloutBlock(type = type, text = text))
                        i++
                        continue
                    }
                }

                // Collapsible Toggle (<details><summary>...</summary>...</details>)
                trimmed.startsWith("<details", ignoreCase = true) -> {
                    var summary = "Resumo"
                    val contentLines = mutableListOf<String>()
                    val summaryMatch = Regex("<summary>(.*?)</summary>", RegexOption.IGNORE_CASE).find(trimmed)
                    if (summaryMatch != null) {
                        summary = summaryMatch.groupValues[1].trim().ifBlank { "Resumo" }
                        val afterSummary = trimmed.substring(summaryMatch.range.last + 1)
                        if (afterSummary.contains("</details>", ignoreCase = true)) {
                            val singleLineBody = afterSummary.substringBefore("</details>").trim()
                            if (singleLineBody.isNotEmpty()) contentLines.add(singleLineBody)
                            blocks.add(ToggleBlock(title = summary, content = contentLines.joinToString("\n").trim()))
                            i++
                            continue
                        }
                        val firstLineTail = afterSummary.trim()
                        if (firstLineTail.isNotEmpty()) contentLines.add(firstLineTail)
                    } else {
                        val afterDetails = trimmed.substringAfter(">", "").trim()
                        if (afterDetails.isNotEmpty() && !afterDetails.contains("</details>", ignoreCase = true)) {
                            contentLines.add(afterDetails)
                        }
                    }
                    i++
                    while (i < lines.size && !lines[i].trim().contains("</details>", ignoreCase = true)) {
                        val l = lines[i].trim()
                        val inlineSummary = Regex("^<summary>(.*?)</summary>$", RegexOption.IGNORE_CASE).find(l)
                        if (inlineSummary != null) {
                            summary = inlineSummary.groupValues[1].trim().ifBlank { "Resumo" }
                        } else {
                            contentLines.add(lines[i])
                        }
                        i++
                    }
                    if (i < lines.size) {
                        val closingBeforeTag = lines[i].substringBefore("</details>").trim()
                        if (closingBeforeTag.isNotEmpty()) contentLines.add(closingBeforeTag)
                        i++ // skip </details>
                    }
                    blocks.add(ToggleBlock(title = summary, content = contentLines.joinToString("\n").trim()))
                    continue
                }

                // Headers
                trimmed.startsWith("##### ") -> {
                    blocks.add(HeadingBlock(level = 5, text = trimmed.removePrefix("##### ")))
                    i++
                    continue
                }
                trimmed.startsWith("#### ") -> {
                    blocks.add(HeadingBlock(level = 4, text = trimmed.removePrefix("#### ")))
                    i++
                    continue
                }
                trimmed.startsWith("### ") -> {
                    blocks.add(HeadingBlock(level = 3, text = trimmed.removePrefix("### ")))
                    i++
                    continue
                }
                trimmed.startsWith("## ") -> {
                    blocks.add(HeadingBlock(level = 2, text = trimmed.removePrefix("## ")))
                    i++
                    continue
                }
                trimmed.startsWith("# ") -> {
                    blocks.add(HeadingBlock(level = 1, text = trimmed.removePrefix("# ")))
                    i++
                    continue
                }

                // Checklist
                trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ") -> {
                    blocks.add(ChecklistBlock(isChecked = true, text = trimmed.substring(6)))
                    i++
                    continue
                }
                trimmed.startsWith("- [ ] ") -> {
                    blocks.add(ChecklistBlock(isChecked = false, text = trimmed.substring(6)))
                    i++
                    continue
                }

                // Bullet
                trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> {
                    blocks.add(BulletBlock(text = trimmed.substring(2)))
                    i++
                    continue
                }

                // Numbered / Ordered List (1., I., a))
                NUMBERED_LINE_REGEX.matches(trimmed) -> {
                    val m = NUMBERED_LINE_REGEX.find(trimmed)!!
                    blocks.add(NumberedBlock(marker = m.groupValues[1], text = m.groupValues[2]))
                    i++
                    continue
                }

                // Quote
                trimmed.startsWith("> ") -> {
                    blocks.add(QuoteBlock(text = trimmed.removePrefix("> ")))
                    i++
                    continue
                }

                // Normal paragraph / text (extract embedded ![alt]url or ![alt](url) into ImageBlocks so exports display media)
                else -> {
                    val inlineImages = IMAGE_INLINE_REGEX.findAll(line).toList()
                    if (inlineImages.isNotEmpty()) {
                        var cursor = 0
                        for (m in inlineImages) {
                            val before = line.substring(cursor, m.range.first).trim()
                            if (before.isNotEmpty()) {
                                blocks.add(TextBlock(text = before))
                            }
                            val rawAlt = m.groupValues[1]
                            val rawUrl = m.groupValues[2].ifEmpty { m.groupValues[3] }
                            blocks.add(parseImageMetaAndUrl(rawAlt, rawUrl))
                            cursor = m.range.last + 1
                        }
                        val after = line.substring(cursor).trim()
                        if (after.isNotEmpty()) {
                            blocks.add(TextBlock(text = after))
                        }
                    } else {
                        blocks.add(TextBlock(text = line))
                    }
                    i++
                }
            }
        }

        return if (blocks.isEmpty()) listOf(TextBlock(text = "")) else blocks
        } catch (_: Throwable) {
            listOf(TextBlock(text = content))
        }
    }

    /**
     * Converts visual blocks back into standard, compliant Markdown
     * for saving in database, exporting, and multi-app interoperability.
     */
    fun blocksToMarkdown(blocks: List<VisualBlock>): String {
        val sb = StringBuilder()
        for ((index, block) in blocks.withIndex()) {
            when (block) {
                is HeadingBlock -> {
                    val prefix = "#".repeat(block.level.coerceIn(1, 5))
                    sb.append("$prefix ${block.text}\n")
                }
                is TextBlock -> {
                    sb.append("${block.text}\n")
                }
                is ChecklistBlock -> {
                    val mark = if (block.isChecked) "x" else " "
                    sb.append("- [$mark] ${block.text}\n")
                }
                is BulletBlock -> {
                    sb.append("- ${block.text}\n")
                }
                is NumberedBlock -> {
                    sb.append("${block.marker} ${block.text}\n")
                }
                is TableBlock -> {
                    val safeHeaders = block.headers.map { it.replace("\n", "<br>").replace("|", "&#124;") }
                    sb.append("| ${safeHeaders.joinToString(" | ")} |\n")
                    sb.append("| ${block.headers.map { "---" }.joinToString(" | ")} |\n")
                    for (row in block.rows) {
                        val safeRow = row.map { it.replace("\n", "<br>").replace("|", "&#124;") }
                        sb.append("| ${safeRow.joinToString(" | ")} |\n")
                    }
                }
                is QuoteBlock -> {
                    sb.append("> ${block.text}\n")
                }
                is CodeBlock -> {
                    sb.append("```${block.language}\n${block.code}\n```\n")
                }
                is MathBlock -> {
                    sb.append("$$ ${block.formula} $$\n")
                }
                is DividerBlock -> {
                    sb.append("---\n")
                }
                is PageBreakBlock -> {
                    sb.append("<!-- pagebreak -->\n")
                }
                is ImageBlock -> {
                    val encodedSide = block.sideText.replace("\n", "<br>").replace("|", "&#124;")
                    val sidePart = if (block.sideText.isNotEmpty()) "|side:$encodedSide" else ""
                    val altPart = if (block.alt.isNotEmpty()) "${block.alt}|" else ""
                    sb.append("![$altPart${block.widthPercent}%|${block.alignment}$sidePart](${block.url})\n")
                }
                is AudioBlock -> {
                    val volPart = if (block.volume < 0.99f || block.volume > 1.01f) "|vol:${(block.volume * 100).toInt()}" else ""
                    val loopPart = if (block.isLoop) "|loop" else ""
                    sb.append("![audio:${block.title}$volPart$loopPart](${block.url})\n")
                }
                is CalloutBlock -> {
                    sb.append("> [!${block.type.uppercase()}] ${block.text}\n")
                }
                is ToggleBlock -> {
                    sb.append("<details><summary>${block.title}</summary>\n${block.content}\n</details>\n")
                }
            }
        }
        return sb.toString().removeSuffix("\n")
    }

    private fun parseTableLines(lines: List<String>): TableBlock? {
        val nonDelimiterRows = lines.mapNotNull { row ->
            val rawCells = row.split("|")
            if (rawCells.size < 2) return@mapNotNull null
            val cells = rawCells.subList(1, rawCells.size - 1).map { rawCell ->
                var c = rawCell
                if (c.startsWith(" ")) c = c.substring(1)
                if (c.endsWith(" ")) c = c.substring(0, c.length - 1)
                c.replace("<br>", "\n").replace("<br/>", "\n").replace("<br />", "\n").replace("&#124;", "|")
            }
            if (cells.all { TABLE_DELIMITER_REGEX.matches(it.trim()) }) null else cells
        }
        if (nonDelimiterRows.isEmpty()) return null
        val headers = nonDelimiterRows.first()
        val dataRows = nonDelimiterRows.drop(1)
        return TableBlock(headers = headers, rows = if (dataRows.isEmpty()) listOf(headers.map { "" }) else dataRows)
    }
}
