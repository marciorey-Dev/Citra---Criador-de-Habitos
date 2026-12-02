package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.*
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.data.model.Note
import com.example.data.model.NoteDocumentType
import com.example.data.model.resolvedDocumentType
import com.example.ui.screens.organization.notes.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

enum class NotePaginationType(val label: String) {
    NONE("Nenhuma"),
    ARABIC("1."),
    ROMAN("I.")
}

enum class BatchExportFormat(
    val id: String,
    val label: String,
    val subtitle: String,
    val extension: String,
    val mimeType: String
) {
    DOCX("DOCX", "Word (.docx)", "Documento editável compatível com estilos e imagens", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    PDF("PDF", "PDF (.pdf)", "Documento diagramado pronto para leitura ou impressão", "pdf", "application/pdf"),
    MARKDOWN("MD", "Markdown (.md)", "Texto puro com formatação completa do Citra", "md", "text/markdown"),
    HTML("HTML", "Página Web (.html)", "Layout interativo com áudios e imagens incorporadas", "html", "text/html"),
    TXT("TXT", "Texto Simples (.txt)", "Conteúdo limpo para máxima compatibilidade", "txt", "text/plain"),
    JSON_BACKUP("JSON", "Pacote Backup (.json)", "Arquivo único com metadados, cores e categorias", "json", "application/json")
}

object NoteExportHelper {

    fun toRoman(num: Int): String {
        if (num <= 0) return num.toString()
        val values = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val symbols = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
        var n = num
        val sb = StringBuilder()
        for (i in values.indices) {
            while (n >= values[i]) {
                sb.append(symbols[i])
                n -= values[i]
            }
        }
        return sb.toString()
    }

    /**
     * Estimates page positions of headings and generates an Index / Table of Contents
     * formatted with title, dotted lines, and (Página X), followed by an automatic page break.
     */
    fun generateTableOfContents(rawMarkdown: String): String {
        // Strip existing TOC if already present before calculating pages
        val cleanInitial = if (rawMarkdown.trimStart().startsWith("# 📑 Índice") || rawMarkdown.trimStart().startsWith("# Índice")) {
            val idxEnd = rawMarkdown.indexOf("<!-- pagebreak -->")
            if (idxEnd != -1) {
                rawMarkdown.substring(idxEnd + "<!-- pagebreak -->".length).trimStart()
            } else {
                rawMarkdown
            }
        } else {
            rawMarkdown
        }

        val blocks = SmoothMarkdownConverter.markdownToBlocks(cleanInitial)
        val pageLimit = 762f
        var curY = 40f
        var curPage = 2 // Since TOC itself occupies Page 1
        val headingsWithPages = mutableListOf<Pair<HeadingBlock, Int>>()

        for (block in blocks) {
            when (block) {
                is PageBreakBlock -> {
                    curPage++
                    curY = 40f
                }
                is HeadingBlock -> {
                    val neededH = 34f
                    if (curY + neededH > pageLimit) {
                        curPage++
                        curY = 40f
                    }
                    headingsWithPages.add(Pair(block, curPage))
                    curY += neededH
                }
                is TextBlock -> {
                    val lines = (block.text.length / 50).coerceAtLeast(1)
                    val neededH = lines * 16f
                    if (curY + neededH > pageLimit) {
                        curPage += (neededH / pageLimit).toInt().coerceAtLeast(1)
                        curY = (curY + neededH) % pageLimit
                    } else {
                        curY += neededH
                    }
                }
                is TableBlock -> {
                    val neededH = (block.rows.size + 1) * 24f
                    if (curY + neededH > pageLimit) {
                        curPage++
                        curY = 40f
                    }
                    curY += neededH
                }
                is CodeBlock -> {
                    val neededH = (block.code.lines().size * 18f) + 24f
                    if (curY + neededH > pageLimit) {
                        curPage++
                        curY = 40f
                    }
                    curY += neededH
                }
                is ImageBlock -> {
                    val neededH = 260f
                    if (curY + neededH > pageLimit) {
                        curPage++
                        curY = 40f
                    }
                    curY += neededH
                }
                else -> {
                    curY += 24f
                    if (curY > pageLimit) {
                        curPage++
                        curY = 40f
                    }
                }
            }
        }

        if (headingsWithPages.isEmpty()) {
            return cleanInitial
        }

        val tocSb = StringBuilder()
        tocSb.append("# 📑 Índice\n\n")
        val targetWidth = 52
        for ((heading, page) in headingsWithPages) {
            val indent = when (heading.level) {
                1 -> ""
                2 -> "  • "
                3 -> "    - "
                else -> "      - "
            }
            val cleanTitle = heading.text.replace(Regex("(?s)<[^>]*>|\\*\\*|\\*|~~|==|`|\\$"), "").trim()
            if (cleanTitle.equals("Índice", ignoreCase = true) || cleanTitle.contains("Índice")) continue

            val prefix = "$indent$cleanTitle "
            val pageSuffix = " página $page"
            val dashesCount = (targetWidth - prefix.length - pageSuffix.length).coerceAtLeast(8)
            val dashes = "-".repeat(dashesCount)
            tocSb.append("$prefix$dashes$pageSuffix\n\n")
        }
        tocSb.append("<!-- pagebreak -->\n\n")

        return tocSb.toString() + cleanInitial
    }


    fun sanitizeFilename(name: String): String {
        val cleaned = name
            .replace(Regex("[\\u0000-\\u001F\\u007F\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .trim()
        return cleaned.take(120).ifBlank { "Nota" }
    }

    private fun getExportDir(context: Context): File {
        val dir = File(context.cacheDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun cleanTextLen(text: String): Int {
        return text.replace(Regex("<[^>]+>|\\*\\*|\\*|~~|==|`|\\$|\\\\ce\\{|\\}"), "").length
    }

    fun formatCodeSpannable(code: String, language: String = "kotlin"): CharSequence {
        val normalized = code.ifBlank { " " }
        val sb = SpannableStringBuilder(normalized)
        val spans = CodeHighlighter.tokenize(normalized, language)
        for (span in spans) {
            sb.setSpan(
                ForegroundColorSpan(span.type.colorInt),
                span.start,
                span.endExclusive,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            when {
                span.type.isBold && span.type.isItalic -> {
                    sb.setSpan(StyleSpan(Typeface.BOLD_ITALIC), span.start, span.endExclusive, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                span.type.isBold -> {
                    sb.setSpan(StyleSpan(Typeface.BOLD), span.start, span.endExclusive, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                span.type.isItalic -> {
                    sb.setSpan(StyleSpan(Typeface.ITALIC), span.start, span.endExclusive, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        return sb
    }

    fun renderCodeHtml(code: String, language: String = "kotlin"): String {
        if (code.isEmpty()) return ""
        val spans = CodeHighlighter.tokenize(code, language)
        val sb = StringBuilder()
        var cursor = 0
        for (span in spans) {
            if (span.start > cursor) {
                sb.append(escapeHtml(code.substring(cursor, span.start)))
            }
            val weightCss = if (span.type.isBold) "font-weight:bold;" else ""
            val styleCss = if (span.type.isItalic) "font-style:italic;" else ""
            sb.append("<span style=\"color:#${span.type.colorHex};$weightCss$styleCss\">")
            sb.append(escapeHtml(code.substring(span.start, span.endExclusive)))
            sb.append("</span>")
            cursor = span.endExclusive
        }
        if (cursor < code.length) {
            sb.append(escapeHtml(code.substring(cursor)))
        }
        return sb.toString()
    }

    private fun renderCodeDocxRuns(code: String, language: String = "kotlin"): String {
        val spans = CodeHighlighter.tokenize(code, language)
        val sb = StringBuilder()
        var spanIdx = 0
        var lineStart = 0
        val lines = code.lines()

        for ((lIdx, line) in lines.withIndex()) {
            val lineEnd = lineStart + line.length
            var cursor = lineStart

            // Advance past any spans that ended before this line
            while (spanIdx < spans.size && spans[spanIdx].endExclusive <= lineStart) {
                spanIdx++
            }

            var localSpanIdx = spanIdx
            while (localSpanIdx < spans.size && spans[localSpanIdx].start < lineEnd) {
                val span = spans[localSpanIdx]
                val segStart = maxOf(span.start, lineStart)
                val segEnd = minOf(span.endExclusive, lineEnd)
                if (segStart > cursor) {
                    val plain = code.substring(cursor, segStart)
                    sb.append("<w:r><w:rPr><w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\"/>")
                    sb.append("<w:sz w:val=\"19\"/><w:color w:val=\"F8FAFC\"/></w:rPr>")
                    sb.append("<w:t xml:space=\"preserve\">${escapeXml(plain)}</w:t></w:r>")
                }
                if (segEnd > segStart) {
                    val tokenText = code.substring(segStart, segEnd)
                    sb.append("<w:r><w:rPr><w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\"/>")
                    if (span.type.isBold) sb.append("<w:b/>")
                    if (span.type.isItalic) sb.append("<w:i/>")
                    sb.append("<w:sz w:val=\"19\"/><w:color w:val=\"${span.type.colorHex}\"/></w:rPr>")
                    sb.append("<w:t xml:space=\"preserve\">${escapeXml(tokenText)}</w:t></w:r>")
                }
                cursor = maxOf(cursor, segEnd)
                if (span.endExclusive <= lineEnd) {
                    localSpanIdx++
                    spanIdx = localSpanIdx
                } else {
                    break
                }
            }

            if (cursor < lineEnd) {
                val tail = code.substring(cursor, lineEnd)
                sb.append("<w:r><w:rPr><w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\"/>")
                sb.append("<w:sz w:val=\"19\"/><w:color w:val=\"F8FAFC\"/></w:rPr>")
                sb.append("<w:t xml:space=\"preserve\">${escapeXml(tail)}</w:t></w:r>")
            } else if (line.isEmpty()) {
                sb.append("<w:r><w:rPr><w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\"/>")
                sb.append("<w:sz w:val=\"19\"/><w:color w:val=\"F8FAFC\"/></w:rPr>")
                sb.append("<w:t xml:space=\"preserve\"> </w:t></w:r>")
            }

            if (lIdx < lines.size - 1) {
                sb.append("<w:r><w:br/></w:r>")
            }
            lineStart = lineEnd + 1
        }
        return sb.toString()
    }

    private fun findBareLatexEnd(text: String, start: Int): Int? {
        if (start >= text.length || text[start] != '\\') return null
        val bareLatexPrefixes = listOf(
            "\\mathbf", "\\mathrm", "\\mathit", "\\textbf", "\\textit",
            "\\frac", "\\dfrac", "\\tfrac", "\\sqrt", "\\ce"
        )
        val matchedCmd = bareLatexPrefixes.firstOrNull { cmd ->
            text.startsWith(cmd, start) &&
                text.getOrNull(start + cmd.length)?.let { it == '{' || it == '[' || it.isWhitespace() } == true
        } ?: return null
        var scan = start
        var hasBraceGroup = false
        val n = text.length
        while (scan < n && (scan - start) <= 2000 && text[scan] != '\n') {
            val ch = text[scan]
            if (ch == '\\') {
                scan++
                while (scan < n && text[scan].isLetter()) scan++
                while (scan < n && text[scan] == '[') {
                    val closeBr = text.indexOf(']', scan + 1)
                    if (closeBr == -1 || closeBr > scan + 64) break
                    scan = closeBr + 1
                }
                while (scan < n && text[scan] == '{') {
                    var depth = 1
                    scan++
                    hasBraceGroup = true
                    while (scan < n && depth > 0) {
                        when (text[scan]) {
                            '\\' -> scan += 2
                            '{' -> { depth++; scan++ }
                            '}' -> { depth--; scan++ }
                            else -> scan++
                        }
                    }
                }
                while (scan < n && (text[scan] == '_' || text[scan] == '^')) {
                    scan++
                    if (scan < n && text[scan] == '{') {
                        var d = 1
                        scan++
                        while (scan < n && d > 0) {
                            when (text[scan]) {
                                '\\' -> scan += 2
                                '{' -> { d++; scan++ }
                                '}' -> { d--; scan++ }
                                else -> scan++
                            }
                        }
                    } else if (scan < n) {
                        scan++
                    }
                }
            } else {
                break
            }
        }
        return if (hasBraceGroup && scan > start + 3) scan else null
    }

    fun formatSpannable(rawText: String, baseColor: Int = Color.parseColor("#0F172A"), themeColor: Int = Color.parseColor("#F97316"), defaultBold: Boolean = false): CharSequence {
        if (rawText.isEmpty()) return ""
        val sb = SpannableStringBuilder()
        var cursor = 0
        val len = rawText.length

        while (cursor < len) {
            // 1. LaTeX Block: $$...$$ or \[...\]
            if (rawText.startsWith("$$", cursor)) {
                val end = rawText.indexOf("$$", cursor + 2)
                if (end != -1) {
                    val inner = rawText.substring(cursor + 2, end)
                    val rendered = LatexFormulaRenderer.renderFormulaToText(inner)
                    val startPos = sb.length
                    sb.append(" $rendered ")
                    sb.setSpan(StyleSpan(Typeface.BOLD_ITALIC), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(themeColor), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 2
                    continue
                }
            }
            if (rawText.startsWith("\\[", cursor)) {
                val end = rawText.indexOf("\\]", cursor + 2)
                if (end != -1) {
                    val inner = rawText.substring(cursor + 2, end)
                    val rendered = LatexFormulaRenderer.renderFormulaToText(inner)
                    val startPos = sb.length
                    sb.append(" $rendered ")
                    sb.setSpan(StyleSpan(Typeface.BOLD_ITALIC), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(themeColor), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 2
                    continue
                }
            }

            // 2. LaTeX Inline: $...$ or \(...\) or bare command runs
            if (rawText.startsWith("$", cursor) && !rawText.startsWith("$$", cursor)) {
                val end = rawText.indexOf("$", cursor + 1)
                if (end != -1 && end > cursor + 1 && !rawText.substring(cursor + 1, end).contains("\n")) {
                    val inner = rawText.substring(cursor + 1, end)
                    val rendered = LatexFormulaRenderer.renderFormulaToText(inner)
                    val startPos = sb.length
                    sb.append(rendered)
                    sb.setSpan(StyleSpan(Typeface.ITALIC), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 1
                    continue
                }
            }
            if (rawText.startsWith("\\(", cursor)) {
                val end = rawText.indexOf("\\)", cursor + 2)
                if (end != -1 && end > cursor + 2 && !rawText.substring(cursor + 2, end).contains("\n")) {
                    val inner = rawText.substring(cursor + 2, end)
                    val rendered = LatexFormulaRenderer.renderFormulaToText(inner)
                    val startPos = sb.length
                    sb.append(rendered)
                    sb.setSpan(StyleSpan(Typeface.ITALIC), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 2
                    continue
                }
            }
            val bareEnd = findBareLatexEnd(rawText, cursor)
            if (bareEnd != null) {
                val inner = rawText.substring(cursor, bareEnd)
                val rendered = LatexFormulaRenderer.renderFormulaToText(inner)
                val startPos = sb.length
                sb.append(rendered)
                sb.setSpan(StyleSpan(Typeface.ITALIC), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                cursor = bareEnd
                continue
            }

            // 3. Bold + Italic: ***text*** or ___text___
            if (rawText.startsWith("***", cursor) || rawText.startsWith("___", cursor)) {
                val token = rawText.substring(cursor, cursor + 3)
                val end = rawText.indexOf(token, cursor + 3)
                if (end != -1 && !rawText.substring(cursor + 3, end).contains("\n")) {
                    val inner = rawText.substring(cursor + 3, end)
                    val startPos = sb.length
                    sb.append(inner)
                    sb.setSpan(StyleSpan(Typeface.BOLD_ITALIC), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 3
                    continue
                }
            }

            // 4. Bold: **text** or __text__
            if (rawText.startsWith("**", cursor) || rawText.startsWith("__", cursor)) {
                val token = rawText.substring(cursor, cursor + 2)
                val end = rawText.indexOf(token, cursor + 2)
                if (end != -1 && !rawText.substring(cursor + 2, end).contains("\n")) {
                    val inner = rawText.substring(cursor + 2, end)
                    val startPos = sb.length
                    // Format inner content for possible nested italic
                    val nested = formatSpannable(inner, baseColor, themeColor, defaultBold = false)
                    sb.append(nested)
                    sb.setSpan(StyleSpan(Typeface.BOLD), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 2
                    continue
                }
            }

            // 5. Strikethrough: ~~text~~
            if (rawText.startsWith("~~", cursor)) {
                val end = rawText.indexOf("~~", cursor + 2)
                if (end != -1 && !rawText.substring(cursor + 2, end).contains("\n")) {
                    val inner = rawText.substring(cursor + 2, end)
                    val startPos = sb.length
                    sb.append(inner)
                    sb.setSpan(StrikethroughSpan(), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 2
                    continue
                }
            }

            // 6. Highlight: ==text==
            if (rawText.startsWith("==", cursor)) {
                val end = rawText.indexOf("==", cursor + 2)
                if (end != -1 && !rawText.substring(cursor + 2, end).contains("\n")) {
                    val inner = rawText.substring(cursor + 2, end)
                    val startPos = sb.length
                    sb.append(inner)
                    sb.setSpan(BackgroundColorSpan(Color.parseColor("#FEF08A")), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(Color.parseColor("#713F12")), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 2
                    continue
                }
            }

            // 7. Underline: <u>text</u>
            if (rawText.startsWith("<u>", cursor)) {
                val end = rawText.indexOf("</u>", cursor + 3)
                if (end != -1) {
                    val inner = rawText.substring(cursor + 3, end)
                    val startPos = sb.length
                    sb.append(inner)
                    sb.setSpan(UnderlineSpan(), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 4
                    continue
                }
            }

            // 8. Inline code: `text`
            if (rawText.startsWith("`", cursor) && !rawText.startsWith("```", cursor)) {
                val end = rawText.indexOf("`", cursor + 1)
                if (end != -1 && !rawText.substring(cursor + 1, end).contains("\n")) {
                    val inner = rawText.substring(cursor + 1, end)
                    val startPos = sb.length
                    sb.append(" $inner ")
                    sb.setSpan(TypefaceSpan("monospace"), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(BackgroundColorSpan(Color.parseColor("#E2E8F0")), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 1
                    continue
                }
            }

            // 9. Italic: *text* or _text_ (ensure not isolated bullet point like "* Item" or multiplication)
            if (rawText.startsWith("*", cursor) && cursor + 1 < len && rawText[cursor + 1] != ' ' && rawText[cursor + 1] != '*') {
                val end = rawText.indexOf("*", cursor + 1)
                if (end != -1 && end > cursor + 1 && rawText[end - 1] != ' ' && !rawText.substring(cursor + 1, end).contains("\n")) {
                    val inner = rawText.substring(cursor + 1, end)
                    val startPos = sb.length
                    sb.append(inner)
                    sb.setSpan(StyleSpan(Typeface.ITALIC), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 1
                    continue
                }
            }
            if (rawText.startsWith("_", cursor) && cursor + 1 < len && rawText[cursor + 1] != ' ' && rawText[cursor + 1] != '_') {
                val end = rawText.indexOf("_", cursor + 1)
                if (end != -1 && end > cursor + 1 && rawText[end - 1] != ' ' && !rawText.substring(cursor + 1, end).contains("\n")) {
                    val inner = rawText.substring(cursor + 1, end)
                    val startPos = sb.length
                    sb.append(inner)
                    sb.setSpan(StyleSpan(Typeface.ITALIC), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = end + 1
                    continue
                }
            }

            // 10. Links: [label](url)
            if (rawText.startsWith("[", cursor) && rawText.indexOf("](", cursor) != -1) {
                val closeLabel = rawText.indexOf("](", cursor)
                val closeUrl = rawText.indexOf(")", closeLabel)
                if (closeUrl != -1 && !rawText.substring(cursor, closeUrl).contains("\n")) {
                    val label = rawText.substring(cursor + 1, closeLabel)
                    val startPos = sb.length
                    sb.append(label)
                    sb.setSpan(ForegroundColorSpan(themeColor), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(UnderlineSpan(), startPos, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    cursor = closeUrl + 1
                    continue
                }
            }

            sb.append(rawText[cursor])
            cursor++
        }
        if (defaultBold && sb.isNotEmpty()) {
            sb.setSpan(StyleSpan(Typeface.BOLD), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    fun loadBitmapFromUrl(context: Context, url: String): Bitmap? {
        if (url.isBlank()) return null
        return MediaStorageHelper.decodeSampledBitmap(
            context = context,
            source = url,
            maxDimensionPx = 1440,
            preferredConfig = Bitmap.Config.ARGB_8888
        )
    }

    fun loadAudioBytes(context: Context, url: String): Pair<ByteArray, String>? {
        if (url.isBlank()) return null
        return try {
            val bytes = if (url.startsWith("content://") || url.startsWith("file://")) {
                val uri = Uri.parse(url)
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } else {
                val file = File(url)
                if (file.exists()) file.readBytes() else null
            }
            if (bytes == null || bytes.isEmpty()) return null
            val mime = when {
                url.endsWith(".mp3", ignoreCase = true) -> "audio/mpeg"
                url.endsWith(".wav", ignoreCase = true) -> "audio/wav"
                url.endsWith(".ogg", ignoreCase = true) -> "audio/ogg"
                else -> "audio/mp4"
            }
            Pair(bytes, mime)
        } catch (_: Exception) {
            null
        }
    }

    private fun colorToHex(colorInt: Int): String {
        return String.format("%06X", 0xFFFFFF and colorInt)
    }

    private fun escapeXml(text: String): String {
        return text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private fun escapeHtml(text: String): String {
        return text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    private fun renderInlineHtml(text: String, themeColorHex: String): String {
        val mathPlaceholders = mutableListOf<String>()
        val preProcessed = StringBuilder()
        var idx = 0
        val n = text.length
        while (idx < n) {
            if (text.startsWith("$$", idx)) {
                val end = text.indexOf("$$", idx + 2)
                if (end != -1) {
                    val rendered = escapeHtml(LatexFormulaRenderer.renderFormulaToText(text.substring(idx + 2, end)))
                    val token = "CITRAMATHTOKEN${mathPlaceholders.size}ENDTOKEN"
                    mathPlaceholders.add("<span class=\"math\" style=\"font-family:'Times New Roman',serif; font-style:italic; font-size:1.02rem; padding:2px 6px; background:#f1f5f9; border-radius:4px; font-weight:600;\">$rendered</span>")
                    preProcessed.append(token)
                    idx = end + 2
                    continue
                }
            }
            if (text.startsWith("\\[", idx)) {
                val end = text.indexOf("\\]", idx + 2)
                if (end != -1) {
                    val rendered = escapeHtml(LatexFormulaRenderer.renderFormulaToText(text.substring(idx + 2, end)))
                    val token = "CITRAMATHTOKEN${mathPlaceholders.size}ENDTOKEN"
                    mathPlaceholders.add("<span class=\"math\" style=\"font-family:'Times New Roman',serif; font-style:italic; font-size:1.02rem; padding:2px 6px; background:#f1f5f9; border-radius:4px; font-weight:600;\">$rendered</span>")
                    preProcessed.append(token)
                    idx = end + 2
                    continue
                }
            }
            if (text[idx] == '$' && !text.startsWith("$$", idx)) {
                val nl = text.indexOf('\n', idx + 1)
                val end = text.indexOf('$', idx + 1)
                if (end > idx + 1 && (nl == -1 || end < nl)) {
                    val rendered = escapeHtml(LatexFormulaRenderer.renderFormulaToText(text.substring(idx + 1, end)))
                    val token = "CITRAMATHTOKEN${mathPlaceholders.size}ENDTOKEN"
                    mathPlaceholders.add("<span style=\"font-family:'Times New Roman',serif; font-style:italic; font-weight:600; padding:1px 5px; background:#f1f5f9; border-radius:4px;\">$rendered</span>")
                    preProcessed.append(token)
                    idx = end + 1
                    continue
                }
            }
            if (text.startsWith("\\(", idx)) {
                val nl = text.indexOf('\n', idx + 2)
                val end = text.indexOf("\\)", idx + 2)
                if (end > idx + 2 && (nl == -1 || end < nl)) {
                    val rendered = escapeHtml(LatexFormulaRenderer.renderFormulaToText(text.substring(idx + 2, end)))
                    val token = "CITRAMATHTOKEN${mathPlaceholders.size}ENDTOKEN"
                    mathPlaceholders.add("<span style=\"font-family:'Times New Roman',serif; font-style:italic; font-weight:600; padding:1px 5px; background:#f1f5f9; border-radius:4px;\">$rendered</span>")
                    preProcessed.append(token)
                    idx = end + 2
                    continue
                }
            }
            val bareEnd = findBareLatexEnd(text, idx)
            if (bareEnd != null) {
                val rendered = escapeHtml(LatexFormulaRenderer.renderFormulaToText(text.substring(idx, bareEnd)))
                val token = "CITRAMATHTOKEN${mathPlaceholders.size}ENDTOKEN"
                mathPlaceholders.add("<span style=\"font-family:'Times New Roman',serif; font-style:italic; font-weight:600; padding:1px 5px; background:#f1f5f9; border-radius:4px;\">$rendered</span>")
                preProcessed.append(token)
                idx = bareEnd
                continue
            }
            preProcessed.append(text[idx])
            idx++
        }

        var result = escapeHtml(preProcessed.toString())
        result = result.replace(Regex("==(.*?)=="), "<mark style=\"background:#fef08a; color:#713f12; padding:1px 4px; border-radius:3px;\">$1</mark>")
        result = result.replace(Regex("&lt;u&gt;(.*?)&lt;/u&gt;"), "<u>$1</u>")
        result = result.replace(Regex("\\*\\*(.*?)\\*\\*"), "<strong>$1</strong>")
        result = result.replace(Regex("(?<!\\*)\\*(?!\\*)(.*?)(?<!\\*)\\*(?!\\*)"), "<em>$1</em>")
        result = result.replace(Regex("_(.*?)_"), "<em>$1</em>")
        result = result.replace(Regex("~~(.*?)~~"), "<del>$1</del>")
        result = result.replace(Regex("`(.*?)`"), "<code style=\"background:#e2e8f0; padding:2px 6px; border-radius:4px;\">$1</code>")
        result = result.replace(Regex("\\[(.*?)\\]\\((.*?)\\)"), "<a href=\"$2\" style=\"color:#$themeColorHex; font-weight:bold;\">$1</a>")
        result = result.replace(Regex("(\\S+)\\|([\\S ]+)"), "<a href=\"$1\" style=\"color:#$themeColorHex; font-weight:bold;\">$2</a>")
        for ((mIdx, htmlSnippet) in mathPlaceholders.withIndex()) {
            result = result.replace("CITRAMATHTOKEN${mIdx}ENDTOKEN", htmlSnippet)
        }
        return result
    }

    private data class InlineSpan(
        val text: String,
        val isBold: Boolean = false,
        val isItalic: Boolean = false,
        val isUnderline: Boolean = false,
        val isStrike: Boolean = false,
        val isHighlight: Boolean = false,
        val isCode: Boolean = false,
        val linkUrl: String? = null
    )

    private fun parseInlineSpans(input: String): List<InlineSpan> {
        if (input.isEmpty()) return emptyList()
        val result = mutableListOf<InlineSpan>()
        val plainBuf = StringBuilder()
        fun flushPlain() {
            if (plainBuf.isNotEmpty()) {
                val plain = plainBuf.toString()
                plainBuf.clear()
                val tokenRegex = Regex(
                    """(\*\*\*.*?\*\*\*|___.*?___|<u>.*?</u>|\*\*.*?\*\*|__.*?__|~~.*?~~|==.*?==|`[^`\n]+`|\[[^\]\n]+\]\([^\)\n]+\)|(?<!\*)\*(?!\*)[^*\n]+(?<!\*)\*(?!\*)|(?<!_)_(?!_)[^_\n]+(?<!_)_(?!_))""",
                    RegexOption.IGNORE_CASE
                )
                var lastIdx = 0
                for (m in tokenRegex.findAll(plain)) {
                    if (m.range.first > lastIdx) {
                        result.add(InlineSpan(text = plain.substring(lastIdx, m.range.first)))
                    }
                    val raw = m.value
                    when {
                        (raw.startsWith("***") && raw.endsWith("***") && raw.length > 6) ||
                            (raw.startsWith("___") && raw.endsWith("___") && raw.length > 6) ->
                            result.add(InlineSpan(text = raw.substring(3, raw.length - 3), isBold = true, isItalic = true))
                        raw.startsWith("<u>", ignoreCase = true) && raw.endsWith("</u>", ignoreCase = true) && raw.length > 7 ->
                            result.add(InlineSpan(text = raw.substring(3, raw.length - 4), isUnderline = true))
                        (raw.startsWith("**") && raw.endsWith("**") && raw.length > 4) ||
                            (raw.startsWith("__") && raw.endsWith("__") && raw.length > 4) ->
                            result.add(InlineSpan(text = raw.substring(2, raw.length - 2), isBold = true))
                        raw.startsWith("~~") && raw.endsWith("~~") && raw.length > 4 ->
                            result.add(InlineSpan(text = raw.substring(2, raw.length - 2), isStrike = true))
                        raw.startsWith("==") && raw.endsWith("==") && raw.length > 4 ->
                            result.add(InlineSpan(text = raw.substring(2, raw.length - 2), isHighlight = true))
                        raw.startsWith("`") && raw.endsWith("`") && raw.length >= 2 ->
                            result.add(InlineSpan(text = raw.substring(1, raw.length - 1), isCode = true))
                        raw.startsWith("[") && raw.contains("](") && raw.endsWith(")") -> {
                            val split = raw.indexOf("](")
                            val label = raw.substring(1, split)
                            val url = raw.substring(split + 2, raw.length - 1)
                            result.add(InlineSpan(text = label, isUnderline = true, linkUrl = url))
                        }
                        (raw.startsWith("*") && raw.endsWith("*") && raw.length > 2) ||
                            (raw.startsWith("_") && raw.endsWith("_") && raw.length > 2) ->
                            result.add(InlineSpan(text = raw.substring(1, raw.length - 1), isItalic = true))
                        else -> result.add(InlineSpan(text = raw))
                    }
                    lastIdx = m.range.last + 1
                }
                if (lastIdx < plain.length) {
                    result.add(InlineSpan(text = plain.substring(lastIdx)))
                }
            }
        }

        var idx = 0
        val n = input.length
        while (idx < n) {
            if (input.startsWith("$$", idx)) {
                val end = input.indexOf("$$", idx + 2)
                if (end != -1) {
                    flushPlain()
                    result.add(InlineSpan(text = LatexFormulaRenderer.renderFormulaToText(input.substring(idx + 2, end)), isItalic = true))
                    idx = end + 2
                    continue
                }
            }
            if (input.startsWith("\\[", idx)) {
                val end = input.indexOf("\\]", idx + 2)
                if (end != -1) {
                    flushPlain()
                    result.add(InlineSpan(text = LatexFormulaRenderer.renderFormulaToText(input.substring(idx + 2, end)), isItalic = true))
                    idx = end + 2
                    continue
                }
            }
            if (input[idx] == '$' && !input.startsWith("$$", idx)) {
                val nl = input.indexOf('\n', idx + 1)
                val end = input.indexOf('$', idx + 1)
                if (end > idx + 1 && (nl == -1 || end < nl)) {
                    flushPlain()
                    result.add(InlineSpan(text = LatexFormulaRenderer.renderFormulaToText(input.substring(idx + 1, end)), isItalic = true))
                    idx = end + 1
                    continue
                }
            }
            if (input.startsWith("\\(", idx)) {
                val nl = input.indexOf('\n', idx + 2)
                val end = input.indexOf("\\)", idx + 2)
                if (end > idx + 2 && (nl == -1 || end < nl)) {
                    flushPlain()
                    result.add(InlineSpan(text = LatexFormulaRenderer.renderFormulaToText(input.substring(idx + 2, end)), isItalic = true))
                    idx = end + 2
                    continue
                }
            }
            val bareEnd = findBareLatexEnd(input, idx)
            if (bareEnd != null) {
                flushPlain()
                result.add(InlineSpan(text = LatexFormulaRenderer.renderFormulaToText(input.substring(idx, bareEnd)), isItalic = true))
                idx = bareEnd
                continue
            }
            plainBuf.append(input[idx])
            idx++
        }
        flushPlain()
        return if (result.isEmpty()) listOf(InlineSpan(text = input)) else result
    }

    private fun renderDocxRuns(
        text: String,
        defaultColorHex: String = "334155",
        defaultBold: Boolean = false,
        defaultItalic: Boolean = false,
        defaultSizeHalfPt: String? = null
    ): String {
        val spans = parseInlineSpans(text)
        val sb = StringBuilder()
        for (span in spans) {
            val escaped = escapeXml(span.text).replace("\n", "</w:t><w:br/><w:t xml:space=\"preserve\">")
            sb.append("<w:r><w:rPr>")
            if (defaultBold || span.isBold) sb.append("<w:b/>")
            if (defaultItalic || span.isItalic) sb.append("<w:i/>")
            if (span.isUnderline) sb.append("<w:u w:val=\"single\"/>")
            if (span.isStrike) sb.append("<w:strike/>")
            if (defaultSizeHalfPt != null) sb.append("<w:sz w:val=\"$defaultSizeHalfPt\"/>")
            if (span.isCode) {
                sb.append("<w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\"/>")
                sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F1F5F9\"/>")
                sb.append("<w:color w:val=\"0F172A\"/>")
            } else {
                if (span.isHighlight) {
                    sb.append("<w:highlight w:val=\"yellow\"/>")
                }
                sb.append("<w:color w:val=\"$defaultColorHex\"/>")
            }
            sb.append("</w:rPr><w:t xml:space=\"preserve\">$escaped</w:t></w:r>")
            if (!span.linkUrl.isNullOrBlank() && span.linkUrl != span.text) {
                sb.append("<w:r><w:rPr><w:sz w:val=\"16\"/><w:color w:val=\"64748B\"/></w:rPr>")
                sb.append("<w:t xml:space=\"preserve\"> (${escapeXml(span.linkUrl)})</w:t></w:r>")
            }
        }
        return sb.toString()
    }

    private fun buildDocxStylesXml(themeHex: String): String {
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri"/><w:sz w:val="22"/></w:rPr></w:rPrDefault>
  </w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:pPr><w:spacing w:after="140" w:line="276" w:lineRule="auto"/></w:pPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:outlineLvl w:val="0"/><w:spacing w:before="280" w:after="100"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="36"/><w:color w:val="$themeHex"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:outlineLvl w:val="1"/><w:spacing w:before="240" w:after="90"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="32"/><w:color w:val="1E293B"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading3">
    <w:name w:val="heading 3"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:outlineLvl w:val="2"/><w:spacing w:before="200" w:after="80"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="28"/><w:color w:val="$themeHex"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading4">
    <w:name w:val="heading 4"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:outlineLvl w:val="3"/><w:spacing w:before="160" w:after="60"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="26"/><w:color w:val="334155"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading5">
    <w:name w:val="heading 5"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:outlineLvl w:val="4"/><w:spacing w:before="120" w:after="50"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="24"/><w:color w:val="475569"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Quote">
    <w:name w:val="Quote"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:ind w:left="420"/><w:pBdr><w:left w:val="single" w:sz="24" w:space="12" w:color="$themeHex"/></w:pBdr></w:pPr>
    <w:rPr><w:i/><w:color w:val="475569"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="ListParagraph">
    <w:name w:val="List Paragraph"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:ind w:left="720"/></w:pPr>
  </w:style>
</w:styles>"""
    }

    private fun buildDocxNumberingXml(): String {
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:abstractNum w:abstractNumId="1">
    <w:multiLevelType w:val="singleLevel"/>
    <w:lvl w:ilvl="0">
      <w:start w:val="1"/>
      <w:numFmt w:val="bullet"/>
      <w:lvlText w:val="•"/>
      <w:lvlJc w:val="left"/>
      <w:pPr><w:ind w:left="720" w:hanging="360"/></w:pPr>
    </w:lvl>
  </w:abstractNum>
  <w:abstractNum w:abstractNumId="2">
    <w:multiLevelType w:val="singleLevel"/>
    <w:lvl w:ilvl="0">
      <w:start w:val="1"/>
      <w:numFmt w:val="decimal"/>
      <w:lvlText w:val="%1."/>
      <w:lvlJc w:val="left"/>
      <w:pPr><w:ind w:left="720" w:hanging="360"/></w:pPr>
    </w:lvl>
  </w:abstractNum>
  <w:num w:numId="1"><w:abstractNumId w:val="1"/></w:num>
  <w:num w:numId="2"><w:abstractNumId w:val="2"/></w:num>
</w:numbering>"""
    }

    private fun downsampleBitmapForExport(bmp: Bitmap, maxDim: Int = 1600): Bitmap {
        val maxSide = maxOf(bmp.width, bmp.height)
        if (maxSide <= maxDim || bmp.width <= 0 || bmp.height <= 0) return bmp
        val scale = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (bmp.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (bmp.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
    }

    /**
     * Exports Note as a standard styled Microsoft Word (.docx) OpenXML document.
     * Includes styles.xml, numbering.xml, headings, bold/italic/underline/strike/highlight/code combinations,
     * quotes, tables, checklists, real Word bullet & ordered lists, page breaks, TOC headings, and scaled images.
     */
    fun exportToDocx(
        context: Context,
        noteTitle: String,
        noteCategory: String,
        blocks: List<VisualBlock>,
        themeColor: Int = Color.parseColor("#FF6F00"),
        paginationType: NotePaginationType = NotePaginationType.NONE
    ): Uri {
        val file = File(getExportDir(context), "${sanitizeFilename(noteTitle)}.docx")
        writeDocxToFile(
            context = context,
            destFile = file,
            noteTitle = noteTitle,
            noteCategory = noteCategory,
            blocks = blocks,
            themeColor = themeColor,
            paginationType = paginationType
        )
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun writeDocxToFile(
        context: Context,
        destFile: File,
        noteTitle: String,
        noteCategory: String,
        blocks: List<VisualBlock>,
        themeColor: Int = Color.parseColor("#FF6F00"),
        paginationType: NotePaginationType = NotePaginationType.NONE
    ) {
        val themeHex = colorToHex(themeColor)
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
        val displayTitle = noteTitle.ifBlank { "Sem Título" }

        val imageEntries = mutableListOf<Pair<String, ByteArray>>()
        var imageCounter = 0

        val docSb = StringBuilder()
        docSb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        docSb.append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" ")
        docSb.append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" ")
        docSb.append("xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" ")
        docSb.append("xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" ")
        docSb.append("xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">\n")
        docSb.append("<w:body>\n")

        // Title with theme color bottom border
        docSb.append("<w:p><w:pPr>")
        docSb.append("<w:spacing w:before=\"120\" w:after=\"160\"/>")
        docSb.append("<w:pBdr><w:bottom w:val=\"single\" w:sz=\"24\" w:space=\"8\" w:color=\"$themeHex\"/></w:pBdr>")
        docSb.append("</w:pPr>")
        docSb.append("<w:r><w:rPr><w:b/><w:sz w:val=\"48\"/><w:color w:val=\"0F172A\"/></w:rPr>")
        docSb.append("<w:t xml:space=\"preserve\">${escapeXml(displayTitle)}</w:t></w:r></w:p>\n")

        // Metadata: Category & Date
        docSb.append("<w:p><w:pPr><w:spacing w:after=\"260\"/></w:pPr>")
        docSb.append("<w:r><w:rPr><w:b/><w:sz w:val=\"20\"/><w:color w:val=\"$themeHex\"/></w:rPr>")
        docSb.append("<w:t xml:space=\"preserve\">[ Categoria: ${escapeXml(noteCategory)} ] </w:t></w:r>")
        docSb.append("<w:r><w:rPr><w:sz w:val=\"18\"/><w:color w:val=\"64748B\"/></w:rPr>")
        docSb.append("<w:t xml:space=\"preserve\"> • Exportado pelo Citra em $dateStr</w:t></w:r></w:p>\n")

        val numberedLineRegex = Regex("^\\s*(\\d{1,3})[.)]\\s+(.+)$")

        fun appendDocxBlocks(subBlocks: List<VisualBlock>, depth: Int = 0) {
            for (block in subBlocks) {
                when (block) {
                    is HeadingBlock -> {
                        val lvl = block.level.coerceIn(1, 5)
                        val (szVal, colHex, spaceBefore) = when (lvl) {
                            1 -> Triple("36", themeHex, "280")
                            2 -> Triple("32", "1E293B", "240")
                            3 -> Triple("28", themeHex, "200")
                            4 -> Triple("26", "334155", "160")
                            else -> Triple("24", "475569", "120")
                        }
                        docSb.append("<w:p><w:pPr><w:pStyle w:val=\"Heading$lvl\"/><w:spacing w:before=\"$spaceBefore\" w:after=\"100\"/></w:pPr>")
                        docSb.append(renderDocxRuns(block.text.ifBlank { " " }, defaultColorHex = colHex, defaultBold = true, defaultSizeHalfPt = szVal))
                        docSb.append("</w:p>\n")
                    }

                    is TextBlock -> {
                        if (block.text.isNotBlank()) {
                            val subLines = block.text.split("\n")
                            for (sub in subLines) {
                                val trimmed = sub.trim()
                                val orderedMatch = numberedLineRegex.matchEntire(trimmed)
                                if (orderedMatch != null) {
                                    val itemContent = orderedMatch.groupValues[2]
                                    docSb.append("<w:p><w:pPr><w:pStyle w:val=\"ListParagraph\"/>")
                                    docSb.append("<w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"2\"/></w:numPr>")
                                    docSb.append("<w:spacing w:after=\"80\"/></w:pPr>")
                                    docSb.append(renderDocxRuns(itemContent))
                                    docSb.append("</w:p>\n")
                                } else if (trimmed.isNotEmpty()) {
                                    docSb.append("<w:p><w:pPr><w:spacing w:after=\"120\" w:line=\"276\" w:lineRule=\"auto\"/></w:pPr>")
                                    docSb.append(renderDocxRuns(sub))
                                    docSb.append("</w:p>\n")
                                }
                            }
                        } else {
                            docSb.append("<w:p><w:pPr><w:spacing w:after=\"80\"/></w:pPr></w:p>\n")
                        }
                    }

                    is ChecklistBlock -> {
                        val markSymbol = if (block.isChecked) "☑ " else "☐ "
                        val markCol = if (block.isChecked) themeHex else "94A3B8"
                        docSb.append("<w:p><w:pPr><w:ind w:left=\"360\"/><w:spacing w:after=\"80\"/></w:pPr>")
                        docSb.append("<w:r><w:rPr><w:b/><w:sz w:val=\"24\"/><w:color w:val=\"$markCol\"/></w:rPr>")
                        docSb.append("<w:t xml:space=\"preserve\">$markSymbol</w:t></w:r>")
                        if (block.isChecked) {
                            docSb.append("<w:r><w:rPr><w:strike/><w:color w:val=\"94A3B8\"/></w:rPr>")
                            docSb.append("<w:t xml:space=\"preserve\">${escapeXml(block.text)}</w:t></w:r>")
                        } else {
                            docSb.append(renderDocxRuns(block.text))
                        }
                        docSb.append("</w:p>\n")
                    }

                    is BulletBlock -> {
                        docSb.append("<w:p><w:pPr><w:pStyle w:val=\"ListParagraph\"/>")
                        docSb.append("<w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"1\"/></w:numPr>")
                        docSb.append("<w:spacing w:after=\"80\"/></w:pPr>")
                        docSb.append(renderDocxRuns(block.text))
                        docSb.append("</w:p>\n")
                    }

                    is NumberedBlock -> {
                        docSb.append("<w:p><w:pPr><w:ind w:left=\"360\"/><w:spacing w:after=\"80\"/></w:pPr>")
                        docSb.append("<w:r><w:rPr><w:b/><w:color w:val=\"$themeHex\"/></w:rPr>")
                        docSb.append("<w:t xml:space=\"preserve\">${escapeXml(block.marker)} </w:t></w:r>")
                        docSb.append(renderDocxRuns(block.text))
                        docSb.append("</w:p>\n")
                    }

                    is QuoteBlock -> {
                        docSb.append("<w:p><w:pPr><w:pStyle w:val=\"Quote\"/><w:ind w:left=\"420\"/>")
                        docSb.append("<w:pBdr><w:left w:val=\"single\" w:sz=\"24\" w:space=\"12\" w:color=\"$themeHex\"/></w:pBdr>")
                        docSb.append("<w:spacing w:before=\"120\" w:after=\"120\"/></w:pPr>")
                        docSb.append(renderDocxRuns(block.text, defaultColorHex = "475569", defaultItalic = true))
                        docSb.append("</w:p>\n")
                    }

                    is CodeBlock -> {
                        docSb.append("<w:p><w:pPr><w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"0F172A\"/>")
                        docSb.append("<w:ind w:left=\"240\" w:right=\"240\"/>")
                        docSb.append("<w:spacing w:before=\"120\" w:after=\"120\"/></w:pPr>")
                        docSb.append(renderCodeDocxRuns(block.code, block.language))
                        docSb.append("</w:p>\n")
                    }

                    is MathBlock -> {
                        val renderedMath = LatexFormulaRenderer.renderFormulaToText(block.formula)
                        docSb.append("<w:p><w:pPr><w:jc w:val=\"center\"/><w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"EFF6FF\"/>")
                        docSb.append("<w:spacing w:before=\"120\" w:after=\"120\"/></w:pPr>")
                        docSb.append("<w:r><w:rPr><w:rFonts w:ascii=\"Times New Roman\" w:hAnsi=\"Times New Roman\"/>")
                        docSb.append("<w:i/><w:sz w:val=\"24\"/><w:color w:val=\"0F172A\"/></w:rPr>")
                        docSb.append("<w:t xml:space=\"preserve\">${escapeXml(renderedMath)}</w:t></w:r></w:p>\n")
                    }

                    is TableBlock -> {
                        docSb.append("<w:tbl><w:tblPr><w:tblW w:w=\"0\" w:type=\"auto\"/>")
                        docSb.append("<w:tblBorders>")
                        docSb.append("<w:top w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"CBD5E1\"/>")
                        docSb.append("<w:left w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"CBD5E1\"/>")
                        docSb.append("<w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"CBD5E1\"/>")
                        docSb.append("<w:right w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"CBD5E1\"/>")
                        docSb.append("<w:insideH w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"E2E8F0\"/>")
                        docSb.append("<w:insideV w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"E2E8F0\"/>")
                        docSb.append("</w:tblBorders></w:tblPr>\n")

                        docSb.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>")
                        for (header in block.headers) {
                            docSb.append("<w:tc><w:tcPr><w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F8FAFC\"/>")
                            docSb.append("<w:tcMar><w:top w:w=\"120\"/><w:bottom w:w=\"120\"/><w:left w:w=\"140\"/><w:right w:w=\"140\"/></w:tcMar></w:tcPr>")
                            docSb.append("<w:p><w:pPr><w:spacing w:before=\"60\" w:after=\"60\"/></w:pPr>")
                            docSb.append(renderDocxRuns(header.ifBlank { " " }, defaultColorHex = "0F172A", defaultBold = true, defaultSizeHalfPt = "20"))
                            docSb.append("</w:p></w:tc>")
                        }
                        docSb.append("</w:tr>\n")

                        for (row in block.rows) {
                            docSb.append("<w:tr>")
                            for (cIdx in 0 until block.headers.size) {
                                val cellText = if (cIdx < row.size) row[cIdx] else ""
                                docSb.append("<w:tc><w:tcPr><w:tcMar><w:top w:w=\"100\"/><w:bottom w:w=\"100\"/><w:left w:w=\"140\"/><w:right w:w=\"140\"/></w:tcMar></w:tcPr>")
                                docSb.append("<w:p><w:pPr><w:spacing w:before=\"40\" w:after=\"40\"/></w:pPr>")
                                docSb.append(renderDocxRuns(cellText, defaultColorHex = "334155", defaultSizeHalfPt = "20"))
                                docSb.append("</w:p></w:tc>")
                            }
                            docSb.append("</w:tr>\n")
                        }
                        docSb.append("</w:tbl>\n")
                    }

                    is CalloutBlock -> {
                        val calloutCol = when (block.type) {
                            "tip" -> "10B981"
                            "warning" -> "F59E0B"
                            "important" -> "EF4444"
                            else -> themeHex
                        }
                        val calloutBg = when (block.type) {
                            "tip" -> "ECFDF5"
                            "warning" -> "FFFBEB"
                            "important" -> "FEF2F2"
                            else -> "F8FAFC"
                        }
                        docSb.append("<w:p><w:pPr><w:ind w:left=\"300\" w:right=\"300\"/>")
                        docSb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$calloutBg\"/>")
                        docSb.append("<w:pBdr><w:left w:val=\"single\" w:sz=\"28\" w:space=\"12\" w:color=\"$calloutCol\"/></w:pBdr>")
                        docSb.append("<w:spacing w:before=\"140\" w:after=\"140\"/></w:pPr>")
                        docSb.append("<w:r><w:rPr><w:b/><w:color w:val=\"$calloutCol\"/></w:rPr>")
                        docSb.append("<w:t xml:space=\"preserve\">${block.type.uppercase()}: </w:t></w:r>")
                        docSb.append(renderDocxRuns(block.text))
                        docSb.append("</w:p>\n")
                    }

                    is ToggleBlock -> {
                        docSb.append("<w:p><w:pPr><w:spacing w:before=\"100\" w:after=\"60\"/></w:pPr>")
                        docSb.append("<w:r><w:rPr><w:b/><w:color w:val=\"$themeHex\"/></w:rPr>")
                        docSb.append("<w:t xml:space=\"preserve\">▼ ${escapeXml(block.title)}</w:t></w:r></w:p>\n")
                        if (depth < 3 && block.content.isNotBlank()) {
                            val innerBlocks = SmoothMarkdownConverter.markdownToBlocks(block.content)
                            appendDocxBlocks(innerBlocks, depth + 1)
                        } else if (block.content.isNotBlank()) {
                            docSb.append("<w:p><w:pPr><w:ind w:left=\"360\"/><w:spacing w:after=\"100\"/></w:pPr>")
                            docSb.append(renderDocxRuns(block.content))
                            docSb.append("</w:p>\n")
                        }
                    }

                    is DividerBlock -> {
                        docSb.append("<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"12\" w:space=\"1\" w:color=\"$themeHex\"/></w:pBdr>")
                        docSb.append("<w:spacing w:before=\"140\" w:after=\"140\"/></w:pPr></w:p>\n")
                    }

                    is PageBreakBlock -> {
                        docSb.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>\n")
                    }

                    is ImageBlock -> {
                        val rawBmp = loadBitmapFromUrl(context, block.url)
                        if (rawBmp != null) {
                            val bmp = downsampleBitmapForExport(rawBmp, 1600)
                            val bmpW = bmp.width.coerceAtLeast(1)
                            val bmpH = bmp.height.coerceAtLeast(1)
                            imageCounter++
                            val relId = "rIdImg$imageCounter"
                            val bos = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 85, bos)
                            if (bmp !== rawBmp) bmp.recycle()
                            rawBmp.recycle()
                            imageEntries.add(relId to bos.toByteArray())

                            val hasSide = block.widthPercent < 100 && (block.alignment == "left" || block.alignment == "right") && block.sideText.isNotBlank()
                            if (hasSide) {
                                val imgFraction = (block.widthPercent / 100f).coerceIn(0.25f, 0.75f)
                                val totalEmu = 5400000L
                                val imgEmu = (totalEmu * imgFraction).toLong()
                                val textEmu = totalEmu - imgEmu
                                val emuH = ((imgEmu * bmpH) / bmpW).coerceIn(500000L, 6000000L)

                                val imgTwips = imgEmu / 635L
                                val textTwips = textEmu / 635L

                                val drawingXml = buildString {
                                    append("<w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
                                    append("<wp:extent cx=\"$imgEmu\" cy=\"$emuH\"/>")
                                    append("<wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/>")
                                    append("<wp:docPr id=\"$imageCounter\" name=\"Image_$imageCounter\" descr=\"${escapeXml(block.alt)}\"/>")
                                    append("<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
                                    append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                                    append("<pic:pic><pic:nvPicPr><pic:cNvPr id=\"$imageCounter\" name=\"image_$imageCounter.jpeg\"/><pic:cNvPicPr/></pic:nvPicPr>")
                                    append("<pic:blipFill><a:blip r:embed=\"$relId\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
                                    append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$imgEmu\" cy=\"$emuH\"/></a:xfrm>")
                                    append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>")
                                    append("</a:graphicData></a:graphic></wp:inline></w:drawing></w:r>")
                                }

                                val textCellXml = buildString {
                                    val lines = block.sideText.split("\n")
                                    for (l in lines) {
                                        append("<w:p><w:pPr><w:spacing w:before=\"40\" w:after=\"40\"/></w:pPr>${renderDocxRuns(l, defaultSizeHalfPt = "20")}</w:p>")
                                    }
                                }

                                docSb.append("<w:tbl>")
                                docSb.append("<w:tblPr><w:tblW w:w=\"10000\" w:type=\"pct\"/><w:tblBorders><w:top w:val=\"none\"/><w:left w:val=\"none\"/><w:bottom w:val=\"none\"/><w:right w:val=\"none\"/><w:insideH w:val=\"none\"/><w:insideV w:val=\"none\"/></w:tblBorders></w:tblPr>")
                                docSb.append("<w:tr>")
                                if (block.alignment == "left") {
                                    docSb.append("<w:tc><w:tcPr><w:tcW w:w=\"$imgTwips\" w:type=\"dxa\"/><w:vAlign w:val=\"top\"/></w:tcPr><w:p>$drawingXml</w:p></w:tc>")
                                    docSb.append("<w:tc><w:tcPr><w:tcW w:w=\"$textTwips\" w:type=\"dxa\"/><w:vAlign w:val=\"top\"/></w:tcPr>$textCellXml</w:tc>")
                                } else {
                                    docSb.append("<w:tc><w:tcPr><w:tcW w:w=\"$textTwips\" w:type=\"dxa\"/><w:vAlign w:val=\"top\"/></w:tcPr>$textCellXml</w:tc>")
                                    docSb.append("<w:tc><w:tcPr><w:tcW w:w=\"$imgTwips\" w:type=\"dxa\"/><w:vAlign w:val=\"top\"/></w:tcPr><w:p>$drawingXml</w:p></w:tc>")
                                }
                                docSb.append("</w:tr></w:tbl>\n")
                            } else {
                                val maxEmuW = (5400000L * block.widthPercent / 100).coerceIn(1000000L, 5400000L)
                                val emuH = ((maxEmuW * bmpH) / bmpW).coerceIn(500000L, 6000000L)
                                val jcVal = when (block.alignment) {
                                    "left" -> "left"
                                    "right" -> "right"
                                    else -> "center"
                                }
                                docSb.append("<w:p><w:pPr><w:jc w:val=\"$jcVal\"/><w:spacing w:before=\"120\" w:after=\"120\"/></w:pPr>")
                                docSb.append("<w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
                                docSb.append("<wp:extent cx=\"$maxEmuW\" cy=\"$emuH\"/>")
                                docSb.append("<wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/>")
                                docSb.append("<wp:docPr id=\"$imageCounter\" name=\"Image_$imageCounter\" descr=\"${escapeXml(block.alt)}\"/>")
                                docSb.append("<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
                                docSb.append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                                docSb.append("<pic:pic><pic:nvPicPr><pic:cNvPr id=\"$imageCounter\" name=\"image_$imageCounter.jpeg\"/><pic:cNvPicPr/></pic:nvPicPr>")
                                docSb.append("<pic:blipFill><a:blip r:embed=\"$relId\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
                                docSb.append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$maxEmuW\" cy=\"$emuH\"/></a:xfrm>")
                                docSb.append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>")
                                docSb.append("</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>\n")
                            }
                        } else {
                            docSb.append("<w:p><w:pPr><w:spacing w:before=\"80\" w:after=\"80\"/></w:pPr>")
                            docSb.append("<w:r><w:rPr><w:color w:val=\"64748B\"/><w:i/></w:rPr>")
                            docSb.append("<w:t xml:space=\"preserve\">[Imagem: ${escapeXml(block.alt)}]</w:t></w:r></w:p>\n")
                        }
                    }

                    is AudioBlock -> {
                        docSb.append("<w:p><w:pPr><w:ind w:left=\"240\" w:right=\"240\"/>")
                        docSb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F1F5F9\"/>")
                        docSb.append("<w:pBdr><w:left w:val=\"single\" w:sz=\"20\" w:space=\"8\" w:color=\"$themeHex\"/></w:pBdr>")
                        docSb.append("<w:spacing w:before=\"80\" w:after=\"80\"/></w:pPr>")
                        docSb.append("<w:r><w:rPr><w:b/><w:color w:val=\"$themeHex\"/></w:rPr>")
                        docSb.append("<w:t xml:space=\"preserve\">Áudio Citra: </w:t></w:r>")
                        docSb.append("<w:r><w:rPr><w:color w:val=\"0F172A\"/></w:rPr>")
                        docSb.append("<w:t xml:space=\"preserve\">${escapeXml(block.title)}</w:t></w:r></w:p>\n")
                    }
                }
            }
        }
        appendDocxBlocks(blocks, 0)

        // Section properties
        docSb.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>")
        docSb.append("<w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\"/>")
        if (paginationType != NotePaginationType.NONE) {
            val numFmt = if (paginationType == NotePaginationType.ROMAN) "upperRoman" else "decimal"
            docSb.append("<w:footerReference w:type=\"default\" r:id=\"rIdFooter1\"/>")
            docSb.append("<w:pgNumType w:fmt=\"$numFmt\"/>")
        }
        docSb.append("</w:sectPr>\n")
        docSb.append("</w:body></w:document>")

        ZipOutputStream(BufferedOutputStream(FileOutputStream(destFile), 32768)).use { zos ->
            zos.putNextEntry(ZipEntry("[Content_Types].xml"))
            val footerOverride = if (paginationType != NotePaginationType.NONE) {
                "\n  <Override PartName=\"/word/footer1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml\"/>"
            } else ""
            val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="jpeg" ContentType="image/jpeg"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Default Extension="png" ContentType="image/png"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  <Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>$footerOverride
</Types>"""
            zos.write(contentTypes.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("_rels/.rels"))
            val rootRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""
            zos.write(rootRels.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/_rels/document.xml.rels"))
            val docRelsSb = StringBuilder()
            docRelsSb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            docRelsSb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
            docRelsSb.append("  <Relationship Id=\"rIdStyles\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>\n")
            docRelsSb.append("  <Relationship Id=\"rIdNumbering\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering\" Target=\"numbering.xml\"/>\n")
            if (paginationType != NotePaginationType.NONE) {
                docRelsSb.append("  <Relationship Id=\"rIdFooter1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer\" Target=\"footer1.xml\"/>\n")
            }
            for ((idx, item) in imageEntries.withIndex()) {
                val relId = item.first
                docRelsSb.append("  <Relationship Id=\"$relId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/image_${idx + 1}.jpeg\"/>\n")
            }
            docRelsSb.append("</Relationships>")
            zos.write(docRelsSb.toString().toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/styles.xml"))
            zos.write(buildDocxStylesXml(themeHex).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/numbering.xml"))
            zos.write(buildDocxNumberingXml().toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(docSb.toString().toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            if (paginationType != NotePaginationType.NONE) {
                zos.putNextEntry(ZipEntry("word/footer1.xml"))
                val footerXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:ftr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:p>
    <w:pPr><w:jc w:val="right"/></w:pPr>
    <w:r>
      <w:rPr><w:sz w:val="20"/><w:color w:val="94A3B8"/></w:rPr>
      <w:fldSimple w:instr="PAGE"/>
      <w:t>.</w:t>
    </w:r>
  </w:p>
</w:ftr>"""
                zos.write(footerXml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }

            for ((idx, item) in imageEntries.withIndex()) {
                zos.putNextEntry(ZipEntry("word/media/image_${idx + 1}.jpeg"))
                zos.write(item.second)
                zos.closeEntry()
            }
        }
    }

    /**
     * Exports Note as a standard styled PDF document using Android's native PdfDocument.
     * Incorporates app theme colors and renders full embedded images.
     */
    fun exportToPdf(
        context: Context,
        noteTitle: String,
        noteCategory: String,
        blocks: List<VisualBlock>,
        themeColor: Int = Color.parseColor("#FF6F00"),
        paginationType: NotePaginationType = NotePaginationType.NONE
    ): Uri {
        val document = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 40f
        val contentWidth = (pageWidth - (margin * 2)).toInt()

        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        var page = document.startPage(pageInfo)
        var canvas = page.canvas
        var y = margin

        val pageNumPaint = TextPaint().apply {
            color = Color.parseColor("#94A3B8")
            textSize = 10f
            isAntiAlias = true
            textAlign = Paint.Align.RIGHT
        }

        fun drawFooter() {
            if (paginationType != NotePaginationType.NONE) {
                val label = if (paginationType == NotePaginationType.ROMAN) {
                    "${toRoman(pageNumber)}."
                } else {
                    "$pageNumber."
                }
                canvas.drawText(label, margin + contentWidth, pageHeight - 16f, pageNumPaint)
            }
        }

        fun checkNewPage(neededHeight: Float) {
            if (y + neededHeight > pageHeight - margin - 20f) {
                drawFooter()
                document.finishPage(page)
                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                y = margin
            }
        }

        // Header Top Accent Line in Theme Color
        val accentLinePaint = Paint().apply {
            color = themeColor
            strokeWidth = 3f
        }
        canvas.drawLine(margin, y, margin + contentWidth, y, accentLinePaint)
        y += 14f

        // Title
        val titlePaint = TextPaint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 22f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val displayTitle = noteTitle.ifBlank { "Sem Título" }
        val titleLayout = createStaticLayout(displayTitle, titlePaint, contentWidth)
        titleLayout.draw(canvas)
        y += titleLayout.height + 6f

        // Category & Date Badge
        val metaPaint = TextPaint().apply {
            color = themeColor
            textSize = 10f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
        val metaText = "Categoria: $noteCategory  •  Exportado em $dateStr  •  Citra"
        canvas.drawText(metaText, margin, y + 10f, metaPaint)
        y += 20f

        // Divider
        val dividerPaint = Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 1.5f
        }
        canvas.drawLine(margin, y, margin + contentWidth, y, dividerPaint)
        y += 16f

        val bodyPaint = TextPaint().apply {
            color = Color.parseColor("#334155")
            textSize = 12f
            isAntiAlias = true
        }

        val codePaint = TextPaint().apply {
            color = Color.parseColor("#F8FAFC")
            textSize = 10f
            typeface = Typeface.MONOSPACE
            isAntiAlias = true
        }

        val quotePaint = TextPaint().apply {
            color = Color.parseColor("#475569")
            textSize = 11.5f
            textSkewX = -0.25f
            isAntiAlias = true
        }

        // Blocks iteration
        fun renderPdfBlocks(subBlocks: List<VisualBlock>, depth: Int = 0) {
            for (block in subBlocks) {
                when (block) {
                    is HeadingBlock -> {
                        val size = when (block.level) {
                            1 -> 18f
                            2 -> 16f
                            3 -> 14f
                            4 -> 13f
                            else -> 12f
                        }
                        val hPaint = TextPaint().apply {
                            color = if (block.level == 1) themeColor else Color.parseColor("#1E293B")
                            textSize = size
                            isFakeBoldText = true
                            isAntiAlias = true
                        }
                        val formatted = formatSpannable(block.text.ifBlank { " " }, if (block.level == 1) themeColor else Color.parseColor("#1E293B"), themeColor, defaultBold = true)
                        val layout = createStaticLayout(formatted, hPaint, contentWidth)
                        checkNewPage(layout.height + 14f)
                        canvas.save()
                        canvas.translate(margin, y)
                        layout.draw(canvas)
                        canvas.restore()
                        y += layout.height + 10f
                    }

                    is TextBlock -> {
                        if (block.text.isNotBlank()) {
                            val formatted = formatSpannable(block.text, Color.parseColor("#334155"), themeColor)
                            val layout = createStaticLayout(formatted, bodyPaint, contentWidth)
                            checkNewPage(layout.height + 8f)
                            canvas.save()
                            canvas.translate(margin, y)
                            layout.draw(canvas)
                            canvas.restore()
                            y += layout.height + 8f
                        } else {
                            y += 6f
                        }
                    }

                    is ChecklistBlock -> {
                        val indentOffset = 10f
                        val formatted = formatSpannable(block.text.ifBlank { " " }, Color.parseColor("#334155"), themeColor)
                        val textLayout = createStaticLayout(formatted, bodyPaint, contentWidth - 34)
                        checkNewPage(max(16f, textLayout.height.toFloat()) + 6f)

                        val boxPaint = Paint().apply {
                            color = if (block.isChecked) themeColor else Color.parseColor("#94A3B8")
                            style = if (block.isChecked) Paint.Style.FILL else Paint.Style.STROKE
                            strokeWidth = 1.5f
                            isAntiAlias = true
                        }
                        val boxLeft = margin + indentOffset
                        val boxRect = RectF(boxLeft, y + 2f, boxLeft + 12f, y + 14f)
                        canvas.drawRoundRect(boxRect, 3f, 3f, boxPaint)

                        if (block.isChecked) {
                            val checkMarkPaint = Paint().apply {
                                color = Color.WHITE
                                strokeWidth = 1.8f
                                style = Paint.Style.STROKE
                                isAntiAlias = true
                            }
                            canvas.drawLine(boxLeft + 3f, y + 8f, boxLeft + 6f, y + 11f, checkMarkPaint)
                            canvas.drawLine(boxLeft + 6f, y + 11f, boxLeft + 10f, y + 5f, checkMarkPaint)
                        }

                        canvas.save()
                        canvas.translate(boxLeft + 20f, y)
                        textLayout.draw(canvas)
                        canvas.restore()
                        y += textLayout.height + 6f
                    }

                    is BulletBlock -> {
                        val formatted = formatSpannable(block.text.ifBlank { " " }, Color.parseColor("#334155"), themeColor)
                        val textLayout = createStaticLayout(formatted, bodyPaint, contentWidth - 28)
                        checkNewPage(max(14f, textLayout.height.toFloat()) + 6f)

                        val bulletPaint = Paint().apply {
                            color = themeColor
                            style = Paint.Style.FILL
                            isAntiAlias = true
                        }
                        canvas.drawCircle(margin + 12f, y + 6f, 2.5f, bulletPaint)

                        canvas.save()
                        canvas.translate(margin + 24f, y)
                        textLayout.draw(canvas)
                        canvas.restore()
                        y += textLayout.height + 6f
                    }

                    is NumberedBlock -> {
                        val formatted = formatSpannable(block.text.ifBlank { " " }, Color.parseColor("#334155"), themeColor)
                        val textLayout = createStaticLayout(formatted, bodyPaint, contentWidth - 36)
                        checkNewPage(max(14f, textLayout.height.toFloat()) + 6f)

                        val markerPaint = TextPaint(bodyPaint).apply {
                            color = themeColor
                            isFakeBoldText = true
                        }
                        canvas.drawText(block.marker, margin + 8f, y + 11f, markerPaint)

                        canvas.save()
                        canvas.translate(margin + 30f, y)
                        textLayout.draw(canvas)
                        canvas.restore()
                        y += textLayout.height + 6f
                    }

                    is QuoteBlock -> {
                        val formatted = formatSpannable(block.text.ifBlank { " " }, Color.parseColor("#475569"), themeColor)
                        val textLayout = createStaticLayout(formatted, quotePaint, contentWidth - 24)
                        val qHeight = textLayout.height + 8f
                        checkNewPage(qHeight + 8f)

                        val barPaint = Paint().apply {
                            color = themeColor
                            strokeWidth = 3f
                            isAntiAlias = true
                        }
                        canvas.drawLine(margin + 2f, y, margin + 2f, y + qHeight, barPaint)

                        canvas.save()
                        canvas.translate(margin + 14f, y + 2f)
                        textLayout.draw(canvas)
                        canvas.restore()
                        y += qHeight + 8f
                    }

                    is CodeBlock -> {
                        val highlightedCode = formatCodeSpannable(block.code, block.language)
                        val codeLayout = createStaticLayout(highlightedCode, codePaint, contentWidth - 24)
                        val bgHeight = codeLayout.height + 20f
                        checkNewPage(bgHeight + 10f)

                        val bgPaint = Paint().apply {
                            color = Color.parseColor("#0F172A")
                            style = Paint.Style.FILL
                            isAntiAlias = true
                        }
                        val borderPaint = Paint().apply {
                            color = Color.parseColor("#1E293B")
                            style = Paint.Style.STROKE
                            strokeWidth = 1f
                            isAntiAlias = true
                        }
                        val rect = RectF(margin, y, margin + contentWidth, y + bgHeight)
                        canvas.drawRoundRect(rect, 8f, 8f, bgPaint)
                        canvas.drawRoundRect(rect, 8f, 8f, borderPaint)

                        canvas.save()
                        canvas.translate(margin + 12f, y + 10f)
                        codeLayout.draw(canvas)
                        canvas.restore()
                        y += bgHeight + 10f
                    }

                    is MathBlock -> {
                        val mathTextPaint = TextPaint().apply {
                            color = Color.parseColor("#0F172A")
                            textSize = 13f
                            typeface = Typeface.SERIF
                            isAntiAlias = true
                        }
                        val renderedMath = LatexFormulaRenderer.renderFormulaToText(block.formula)
                        val mathSpan = SpannableString(renderedMath).apply {
                            if (isNotEmpty()) {
                                setSpan(StyleSpan(Typeface.BOLD_ITALIC), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                                setSpan(ForegroundColorSpan(themeColor), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                        }
                        val mathLayout = createStaticLayout(mathSpan, mathTextPaint, contentWidth - 24)
                        val bgHeight = mathLayout.height + 16f
                        checkNewPage(bgHeight + 8f)

                        val bgPaint = Paint().apply {
                            color = Color.parseColor("#FEF3C7")
                            style = Paint.Style.FILL
                            isAntiAlias = true
                        }
                        val borderPaint = Paint().apply {
                            color = Color.parseColor("#FDE68A")
                            style = Paint.Style.STROKE
                            strokeWidth = 1f
                        }
                        val rect = RectF(margin, y, margin + contentWidth, y + bgHeight)
                        canvas.drawRoundRect(rect, 8f, 8f, bgPaint)
                        canvas.drawRoundRect(rect, 8f, 8f, borderPaint)

                        canvas.save()
                        canvas.translate(margin + 12f, y + 8f)
                        mathLayout.draw(canvas)
                        canvas.restore()
                        y += bgHeight + 8f
                    }

                    is TableBlock -> {
                        val numCols = block.headers.size.coerceAtLeast(1)
                        val colWeights = FloatArray(numCols) { cIdx ->
                            val headerLen = (block.headers.getOrNull(cIdx) ?: "").replace(Regex("(?s)<[^>]*>|\\*\\*|\\*|~~|==|`|\\$"), "").trim().length
                            var maxRowLen = 0
                            for (r in block.rows) {
                                val cell = (r.getOrNull(cIdx) ?: "").replace(Regex("(?s)<[^>]*>|\\*\\*|\\*|~~|==|`|\\$"), "").trim().length
                                if (cell > maxRowLen) maxRowLen = cell
                            }
                            maxOf(headerLen, maxRowLen).coerceAtLeast(4).toFloat()
                        }
                        val totalWeight = colWeights.sum().coerceAtLeast(1f)
                        val colWidths = colWeights.map { (it / totalWeight) * contentWidth }

                        val tableHeaderPaint = Paint().apply {
                            color = Color.parseColor("#F8FAFC")
                            style = Paint.Style.FILL
                        }
                        val cellBorderPaint = Paint().apply {
                            color = Color.parseColor("#CBD5E1")
                            style = Paint.Style.STROKE
                            strokeWidth = 1f
                        }
                        val tableTextPaint = TextPaint().apply {
                            color = Color.parseColor("#0F172A")
                            textSize = 9.5f
                            isAntiAlias = true
                        }

                        val headerLayouts = block.headers.mapIndexed { cIdx, header ->
                            val cWidth = (colWidths[cIdx] - 8f).toInt().coerceAtLeast(20)
                            createStaticLayout(formatSpannable(header, Color.parseColor("#0F172A"), themeColor, defaultBold = true), tableTextPaint, cWidth)
                        }
                        val headerRowH = (headerLayouts.maxOfOrNull { it.height } ?: 16).toFloat() + 10f
                        checkNewPage(headerRowH + 10f)

                        canvas.drawRect(margin, y, margin + contentWidth, y + headerRowH, tableHeaderPaint)
                        canvas.drawRect(margin, y, margin + contentWidth, y + headerRowH, cellBorderPaint)

                        var curX = margin
                        for (cIdx in 0 until numCols) {
                            val cW = colWidths[cIdx]
                            canvas.drawLine(curX, y, curX, y + headerRowH, cellBorderPaint)
                            if (cIdx < headerLayouts.size) {
                                canvas.save()
                                canvas.translate(curX + 4f, y + 5f)
                                headerLayouts[cIdx].draw(canvas)
                                canvas.restore()
                            }
                            curX += cW
                        }
                        canvas.drawLine(margin + contentWidth, y, margin + contentWidth, y + headerRowH, cellBorderPaint)
                        y += headerRowH

                        for (row in block.rows) {
                            val rowLayouts = (0 until numCols).map { cIdx ->
                                val cellText = if (cIdx < row.size) row[cIdx] else ""
                                val cWidth = (colWidths[cIdx] - 8f).toInt().coerceAtLeast(20)
                                createStaticLayout(formatSpannable(cellText, Color.parseColor("#334155"), themeColor), tableTextPaint, cWidth)
                            }
                            val rowH = (rowLayouts.maxOfOrNull { it.height } ?: 14).toFloat() + 8f
                            checkNewPage(rowH + 6f)

                            canvas.drawRect(margin, y, margin + contentWidth, y + rowH, cellBorderPaint)
                            curX = margin
                            for (cIdx in 0 until numCols) {
                                val cW = colWidths[cIdx]
                                canvas.drawLine(curX, y, curX, y + rowH, cellBorderPaint)
                                if (cIdx < rowLayouts.size) {
                                    canvas.save()
                                    canvas.translate(curX + 4f, y + 4f)
                                    rowLayouts[cIdx].draw(canvas)
                                    canvas.restore()
                                }
                                curX += cW
                            }
                            canvas.drawLine(margin + contentWidth, y, margin + contentWidth, y + rowH, cellBorderPaint)
                            y += rowH
                        }
                        y += 10f
                    }

                    is CalloutBlock -> {
                        val calloutBorderColor = when (block.type) {
                            "tip" -> Color.parseColor("#10B981")
                            "warning" -> Color.parseColor("#F59E0B")
                            "important" -> Color.parseColor("#EF4444")
                            else -> themeColor
                        }
                        val calloutBgColor = when (block.type) {
                            "tip" -> Color.parseColor("#ECFDF5")
                            "warning" -> Color.parseColor("#FFFBEB")
                            "important" -> Color.parseColor("#FEF2F2")
                            else -> Color.parseColor("#F8FAFC")
                        }
                        val formatted = formatSpannable(block.text, Color.parseColor("#1E293B"), themeColor)
                        val cTextLayout = createStaticLayout(formatted, bodyPaint, contentWidth - 30)
                        val cHeight = cTextLayout.height + 20f
                        checkNewPage(cHeight + 8f)

                        val cBgPaint = Paint().apply {
                            color = calloutBgColor
                            style = Paint.Style.FILL
                        }
                        val cBorderPaint = Paint().apply {
                            color = calloutBorderColor
                            strokeWidth = 3f
                        }
                        val cRect = RectF(margin, y, margin + contentWidth, y + cHeight)
                        canvas.drawRoundRect(cRect, 8f, 8f, cBgPaint)
                        canvas.drawLine(margin, y, margin, y + cHeight, cBorderPaint)

                        canvas.save()
                        canvas.translate(margin + 16f, y + 10f)
                        cTextLayout.draw(canvas)
                        canvas.restore()
                        y += cHeight + 8f
                    }

                    is ToggleBlock -> {
                        val tTitlePaint = TextPaint().apply {
                            color = themeColor
                            textSize = 13f
                            isFakeBoldText = true
                            isAntiAlias = true
                        }
                        val formattedTitle = formatSpannable("▼ ${block.title}", themeColor, themeColor, defaultBold = true)
                        val tTitleLayout = createStaticLayout(formattedTitle, tTitlePaint, contentWidth - 10)
                        checkNewPage(tTitleLayout.height + 12f)

                        canvas.save()
                        canvas.translate(margin, y)
                        tTitleLayout.draw(canvas)
                        canvas.restore()
                        y += tTitleLayout.height + 4f

                        if (depth < 3 && block.content.isNotBlank()) {
                            val innerBlocks = SmoothMarkdownConverter.markdownToBlocks(block.content)
                            renderPdfBlocks(innerBlocks, depth + 1)
                        } else if (block.content.isNotBlank()) {
                            val formattedContent = formatSpannable(block.content, Color.parseColor("#334155"), themeColor)
                            val tContentLayout = createStaticLayout(formattedContent, bodyPaint, contentWidth - 20)
                            checkNewPage(tContentLayout.height + 8f)
                            canvas.save()
                            canvas.translate(margin + 14f, y)
                            tContentLayout.draw(canvas)
                            canvas.restore()
                            y += tContentLayout.height + 8f
                        }
                    }

                    is DividerBlock -> {
                        checkNewPage(16f)
                        canvas.drawLine(margin, y + 6f, margin + contentWidth, y + 6f, dividerPaint)
                        y += 16f
                    }

                    is PageBreakBlock -> {
                        drawFooter()
                        document.finishPage(page)
                        pageNumber++
                        pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                        page = document.startPage(pageInfo)
                        canvas = page.canvas
                        y = margin
                    }

                    is ImageBlock -> {
                        val bmp = loadBitmapFromUrl(context, block.url)
                        if (bmp != null) {
                            val hasSide = block.widthPercent < 100 && (block.alignment == "left" || block.alignment == "right") && block.sideText.isNotBlank()
                            if (hasSide) {
                                val imgFraction = (block.widthPercent / 100f).coerceIn(0.25f, 0.75f)
                                val gap = 14f
                                val totalAvailable = contentWidth - gap
                                val imgW = totalAvailable * imgFraction
                                val textW = totalAvailable * (1f - imgFraction)
                                val scale = (imgW / bmp.width.toFloat()).coerceAtMost(360f / bmp.height.toFloat())
                                val drawW = bmp.width * scale
                                val drawH = bmp.height * scale

                                val textLayout = createStaticLayout(block.sideText, bodyPaint, textW.toInt().coerceAtLeast(60))
                                val rowH = maxOf(drawH, textLayout.height.toFloat())
                                checkNewPage(rowH + 16f)

                                val (imgX, textX) = if (block.alignment == "left") {
                                    Pair(margin, margin + imgW + gap)
                                } else {
                                    Pair(margin + textW + gap, margin)
                                }

                                val rect = RectF(imgX, y, imgX + drawW, y + drawH)
                                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                                canvas.drawBitmap(bmp, null, rect, paint)

                                canvas.save()
                                canvas.translate(textX, y)
                                textLayout.draw(canvas)
                                canvas.restore()

                                y += rowH + 16f
                            } else {
                                val maxW = (contentWidth.toFloat() * (block.widthPercent.toFloat() / 100f)).coerceAtLeast(100f)
                                val scale = (maxW / bmp.width.toFloat()).coerceAtMost(360f / bmp.height.toFloat())
                                val drawW = bmp.width * scale
                                val drawH = bmp.height * scale
                                checkNewPage(drawH + 16f)

                                val drawX = when (block.alignment) {
                                    "left" -> margin
                                    "right" -> margin + contentWidth - drawW
                                    else -> margin + (contentWidth - drawW) / 2f
                                }
                                val rect = RectF(drawX, y, drawX + drawW, y + drawH)
                                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                                canvas.drawBitmap(bmp, null, rect, paint)
                                y += drawH + 14f
                            }
                        } else {
                            checkNewPage(26f)
                            val imgLabel = if (block.alt.isNotBlank()) "[Imagem: ${block.alt}]" else "[Imagem]"
                            canvas.drawText(imgLabel, margin, y + 14f, metaPaint)
                            y += 24f
                        }
                    }

                    is AudioBlock -> {
                        checkNewPage(30f)
                        val audioLabel = "[Áudio Citra: ${block.title}]"
                        canvas.drawText(audioLabel, margin, y + 14f, metaPaint)
                        y += 24f
                    }
                }
            }
        }
        renderPdfBlocks(blocks, 0)

        drawFooter()
        document.finishPage(page)

        val file = File(getExportDir(context), "${sanitizeFilename(noteTitle)}.pdf")
        val outputStream = FileOutputStream(file)
        document.writeTo(outputStream)
        outputStream.flush()
        outputStream.close()
        document.close()

        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    /**
     * Generates a complete standalone HTML document with modern responsive CSS,
     * embedding images as Base64 and transforming audio tracks into an advanced interactive player art piece!
     */
    fun exportToHtml(
        context: Context,
        noteTitle: String,
        noteCategory: String,
        blocks: List<VisualBlock>,
        themeColor: Int = Color.parseColor("#FF6F00")
    ): String {
        val themeHex = colorToHex(themeColor)
        val title = noteTitle.ifBlank { "Sem Título" }
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
        val sb = StringBuilder()

        sb.append("<!DOCTYPE html>\n<html lang=\"pt-BR\">\n<head>\n")
        sb.append("<meta charset=\"utf-8\">\n")
        sb.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n")
        sb.append("<title>${escapeHtml(title)} - Citra</title>\n")
        sb.append("<style>\n")
        sb.append("*, *::before, *::after { box-sizing: border-box; }\n")
        sb.append("html, body { max-width: 100%; overflow-x: hidden; }\n")
        sb.append(":root { --primary: #$themeHex; --primary-light: #$themeHex" + "1A; --primary-dark: #$themeHex; }\n")
        sb.append("body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; line-height: 1.6; color: #1e293b; max-width: 720px; margin: 16px auto; padding: 0 12px; background: #f8fafc; overflow-wrap: anywhere; word-break: break-word; }\n")
        sb.append(".card { background: #ffffff; padding: 24px; border-radius: 16px; box-shadow: 0 8px 24px rgba(0,0,0,0.06); border: 1px solid #e2e8f0; width: 100%; overflow: hidden; }\n")
        sb.append("h1 { color: #0f172a; border-bottom: 3px solid var(--primary); padding-bottom: 10px; margin-top: 0; font-size: 1.65rem; word-break: break-word; }\n")
        sb.append("h2, h3, h4, p, li, blockquote, summary { overflow-wrap: anywhere; }\n")
        sb.append(".meta { color: #64748b; font-size: 0.85rem; margin-bottom: 20px; display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }\n")
        sb.append(".badge { background: var(--primary-light); color: var(--primary); padding: 4px 10px; border-radius: 12px; font-weight: bold; font-size: 0.8rem; border: 1px solid var(--primary); }\n")
        sb.append("blockquote { border-left: 4px solid var(--primary); margin: 14px 0; padding: 10px 16px; background: var(--primary-light); border-radius: 0 10px 10px 0; color: #334155; }\n")
        sb.append("pre { background: #0f172a; color: #f8fafc; padding: 14px; border-radius: 12px; overflow-x: auto; max-width: 100%; font-family: monospace; font-size: 0.86rem; }\n")
        sb.append(".table-wrap { width: 100%; overflow-x: auto; -webkit-overflow-scrolling: touch; margin: 16px 0; border-radius: 8px; border: 1px solid #cbd5e1; }\n")
        sb.append("table { width: 100%; border-collapse: collapse; margin: 0; min-width: 100%; }\n")
        sb.append("th, td { border: 1px solid #cbd5e1; padding: 8px 12px; text-align: left; vertical-align: top; }\n")
        sb.append("th { background: #f1f5f9; border-bottom: 2px solid var(--primary); font-weight: bold; }\n")
        sb.append(".callout { padding: 12px 14px; border-radius: 12px; margin: 14px 0; border-left: 5px solid; }\n")
        sb.append(".callout-info { background: #eff6ff; border-color: var(--primary); color: #1e3a8a; }\n")
        sb.append(".callout-tip { background: #ecfdf5; border-color: #10b981; color: #064e3b; }\n")
        sb.append(".callout-warning { background: #fffbeb; border-color: #f59e0b; color: #78350f; }\n")
        sb.append(".callout-important { background: #fef2f2; border-color: #ef4444; color: #7f1d1d; }\n")
        sb.append(".checklist-item { display: flex; align-items: flex-start; gap: 10px; margin: 8px 0; }\n")
        sb.append(".checked { text-decoration: line-through; color: #94a3b8; }\n")
        sb.append("details { background: #f1f5f9; padding: 12px 14px; border-radius: 10px; margin: 12px 0; border-left: 3px solid var(--primary); }\n")
        sb.append("summary { font-weight: bold; cursor: pointer; color: #0f172a; }\n")
        sb.append(".math { background: #f8fafc; font-family: 'Times New Roman', serif; font-size: 1.08rem; padding: 12px; border-radius: 10px; border: 1px dashed #cbd5e1; text-align: center; overflow-x: auto; max-width: 100%; }\n")
        sb.append("img.note-img { max-width: 100%; height: auto; border-radius: 12px; box-shadow: 0 4px 14px rgba(0,0,0,0.08); margin: 8px 0; display: block; }\n")
        sb.append(".media-side { display: flex; align-items: flex-start; gap: 14px; margin: 14px 0; }\n")
        sb.append(".media-side.align-right { flex-direction: row-reverse; }\n")
        sb.append(".media-side-img { flex-shrink: 0; max-width: 100%; }\n")
        sb.append(".media-side-text { flex: 1 1 0%; min-width: 0; font-size: 0.94rem; line-height: 1.55; color: #1e293b; overflow-wrap: anywhere; }\n")

        // Advanced Interactive Audio Player Styles
        sb.append("/* Advanced Citra Audio Player Art */\n")
        sb.append(".citra-audio-card { background: linear-gradient(135deg, #1e293b 0%, #0f172a 100%); color: #f8fafc; padding: 16px; border-radius: 16px; margin: 16px 0; border: 1px solid var(--primary); box-shadow: 0 8px 20px rgba(0,0,0,0.14); display: flex; flex-direction: column; gap: 12px; width: 100%; }\n")
        sb.append(".audio-header { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }\n")
        sb.append(".audio-title-group { display: flex; align-items: center; gap: 10px; min-width: 0; flex: 1; }\n")
        sb.append(".vinyl-art { width: 44px; height: 44px; min-width: 44px; border-radius: 50%; background: radial-gradient(circle, #334155 35%, #0f172a 70%); border: 2px solid var(--primary); display: flex; align-items: center; justify-content: center; box-shadow: 0 0 10px var(--primary); }\n")
        sb.append(".wave-bars { display: flex; align-items: flex-end; gap: 3px; height: 24px; }\n")
        sb.append(".wave-bar { width: 4px; border-radius: 2px; background: var(--primary); animation: waveAnim 1.2s infinite ease-in-out; }\n")
        sb.append("@keyframes waveAnim { 0%, 100% { height: 6px; } 50% { height: 22px; } }\n")
        sb.append(".audio-controls { display: flex; align-items: center; gap: 10px; width: 100%; }\n")
        sb.append(".play-btn { width: 40px; height: 40px; min-width: 40px; border-radius: 50%; border: none; background: var(--primary); color: white; cursor: pointer; font-size: 16px; display: flex; align-items: center; justify-content: center; transition: transform 0.2s; }\n")
        sb.append(".play-btn:hover { transform: scale(1.08); }\n")
        sb.append(".scrubber { flex: 1; min-width: 0; accent-color: var(--primary); height: 6px; border-radius: 3px; cursor: pointer; }\n")
        sb.append(".time-label { font-size: 0.78rem; font-family: monospace; color: #94a3b8; min-width: 54px; text-align: right; }\n")
        sb.append(".footer { margin-top: 32px; text-align: center; font-size: 0.8rem; color: #94a3b8; }\n")
        sb.append("@media (max-width: 640px) {\n")
        sb.append("  body { margin: 8px auto; padding: 0 8px; font-size: 0.94rem; }\n")
        sb.append("  .card { padding: 14px 12px; border-radius: 14px; }\n")
        sb.append("  h1 { font-size: 1.38rem; }\n")
        sb.append("  th, td { padding: 7px 9px; font-size: 0.86rem; }\n")
        sb.append("  details { padding: 10px 12px; }\n")
        sb.append("  .citra-audio-card { padding: 14px; border-radius: 14px; }\n")
        sb.append("  .media-side, .media-side.align-right { flex-direction: column !important; }\n")
        sb.append("  .media-side-img, .media-side-text { width: 100% !important; }\n")
        sb.append("  img.note-img { width: 100% !important; height: auto !important; }\n")
        sb.append("}\n")
        sb.append("</style>\n</head>\n<body>\n<div class=\"card\">\n")
        sb.append("<h1>${escapeHtml(title)}</h1>\n")
        sb.append("<div class=\"meta\"><span class=\"badge\">$noteCategory</span><span>Exportado em $dateStr</span><span>Citra</span></div>\n")

        var audioIndex = 0
        fun appendHtmlBlocks(subBlocks: List<VisualBlock>, depth: Int = 0) {
            for (block in subBlocks) {
                when (block) {
                    is HeadingBlock -> sb.append("<h${block.level}>${renderInlineHtml(block.text, themeHex)}</h${block.level}>\n")
                    is TextBlock -> if (block.text.isNotBlank()) sb.append("<p>${renderInlineHtml(block.text, themeHex)}</p>\n")
                    is ChecklistBlock -> {
                        val chk = if (block.isChecked) "checked" else ""
                        val cls = if (block.isChecked) "checked" else ""
                        sb.append("<div class=\"checklist-item\" style=\"margin-left:12px;\"><input type=\"checkbox\" $chk disabled style=\"accent-color:var(--primary); flex-shrink:0;\"><span class=\"$cls\">${renderInlineHtml(block.text, themeHex)}</span></div>\n")
                    }
                    is BulletBlock -> sb.append("<ul style=\"margin-left:14px; padding-left:14px;\"><li>${renderInlineHtml(block.text, themeHex)}</li></ul>\n")
                    is NumberedBlock -> sb.append("<div style=\"margin:6px 0 6px 14px;\"><strong style=\"color:var(--primary); margin-right:6px;\">${escapeHtml(block.marker)}</strong>${renderInlineHtml(block.text, themeHex)}</div>\n")
                    is QuoteBlock -> sb.append("<blockquote>${renderInlineHtml(block.text, themeHex)}</blockquote>\n")
                    is CodeBlock -> sb.append("<pre><code class=\"language-${escapeHtml(block.language)}\">${renderCodeHtml(block.code, block.language)}</code></pre>\n")
                    is MathBlock -> {
                        val rendered = escapeHtml(LatexFormulaRenderer.renderFormulaToText(block.formula))
                        sb.append("<div class=\"math\">$rendered</div>\n")
                    }
                    is TableBlock -> {
                        sb.append("<div class=\"table-wrap\"><table><thead><tr>")
                        for (h in block.headers) sb.append("<th>${renderInlineHtml(h, themeHex)}</th>")
                        sb.append("</tr></thead><tbody>\n")
                        for (row in block.rows) {
                            sb.append("<tr>")
                            for (c in row) sb.append("<td>${renderInlineHtml(c, themeHex)}</td>")
                            sb.append("</tr>\n")
                        }
                        sb.append("</tbody></table></div>\n")
                    }
                    is CalloutBlock -> sb.append("<div class=\"callout callout-${block.type}\"><strong>${block.type.uppercase()}:</strong> ${renderInlineHtml(block.text, themeHex)}</div>\n")
                    is ToggleBlock -> {
                        sb.append("<details open><summary>${escapeHtml(block.title)}</summary>\n")
                        if (depth < 3 && block.content.isNotBlank()) {
                            sb.append("<div style=\"margin-top:8px;\">\n")
                            appendHtmlBlocks(SmoothMarkdownConverter.markdownToBlocks(block.content), depth + 1)
                            sb.append("</div>\n")
                        } else if (block.content.isNotBlank()) {
                            sb.append("<p>${renderInlineHtml(block.content, themeHex)}</p>")
                        }
                        sb.append("</details>\n")
                    }
                    is DividerBlock -> sb.append("<hr style=\"border:none; border-top: 2px solid var(--primary); margin: 20px 0;\">\n")
                    is PageBreakBlock -> sb.append("<div style=\"page-break-after: always; break-after: page; height: 0; margin: 0; padding: 0;\"></div>\n")

                    is ImageBlock -> {
                        val bmp = loadBitmapFromUrl(context, block.url)
                        val imgSrc = if (bmp != null) {
                            val bos = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 85, bos)
                            val b64 = Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
                            "data:image/jpeg;base64,$b64"
                        } else if (block.url.startsWith("http://") || block.url.startsWith("https://")) {
                            block.url
                        } else ""

                        if (imgSrc.isNotBlank()) {
                            val hasSide = block.widthPercent < 100 && (block.alignment == "left" || block.alignment == "right") && block.sideText.isNotBlank()
                            if (hasSide) {
                                val alignClass = if (block.alignment == "right") " align-right" else ""
                                val imgPercent = block.widthPercent.coerceIn(25, 75)
                                val textPercent = 100 - imgPercent
                                sb.append("<div class=\"media-side$alignClass\">\n")
                                sb.append("  <div class=\"media-side-img\" style=\"width:$imgPercent%;\">\n")
                                sb.append("    <img class=\"note-img\" src=\"$imgSrc\" alt=\"${escapeHtml(block.alt)}\" style=\"width:100%; border-radius:8px;\">\n")
                                sb.append("  </div>\n")
                                sb.append("  <div class=\"media-side-text\" style=\"width:$textPercent%;\">\n")
                                sb.append("    ${renderInlineHtml(block.sideText.replace("\n", "<br>"), themeHex)}\n")
                                sb.append("  </div>\n")
                                sb.append("</div>\n")
                            } else {
                                sb.append("<div style=\"text-align:${block.alignment}; margin:14px 0;\">\n")
                                sb.append("  <img class=\"note-img\" src=\"$imgSrc\" alt=\"${escapeHtml(block.alt)}\" style=\"width:${block.widthPercent}%; display:inline-block;\">\n")
                                sb.append("</div>\n")
                            }
                        } else {
                            sb.append("<p style=\"color:#64748b; font-style:italic;\">[Imagem: ${escapeHtml(block.alt)}]</p>\n")
                        }
                    }

                    is AudioBlock -> {
                        audioIndex++
                        val playerId = "citra_audio_$audioIndex"
                        val audioData = loadAudioBytes(context, block.url)
                        val audioSrc = if (audioData != null) {
                            val b64 = Base64.encodeToString(audioData.first, Base64.NO_WRAP)
                            "data:${audioData.second};base64,$b64"
                        } else if (block.url.startsWith("http://") || block.url.startsWith("https://")) {
                            block.url
                        } else ""

                        sb.append("<div class=\"citra-audio-card\">\n")
                        sb.append("  <div class=\"audio-header\">\n")
                        sb.append("    <div class=\"audio-title-group\">\n")
                        sb.append("      <div class=\"vinyl-art\">🎵</div>\n")
                        sb.append("      <div style=\"min-width:0;\">\n")
                        sb.append("        <strong style=\"color:#f8fafc;\">${escapeHtml(block.title)}</strong>\n")
                        sb.append("        <div style=\"font-size:0.75rem; color:#94a3b8;\">Áudio Incorporado Citra</div>\n")
                        sb.append("      </div>\n")
                        sb.append("    </div>\n")
                        sb.append("    <div class=\"wave-bars\">\n")
                        sb.append("      <div class=\"wave-bar\" style=\"animation-delay:0.1s;\"></div>\n")
                        sb.append("      <div class=\"wave-bar\" style=\"animation-delay:0.3s;\"></div>\n")
                        sb.append("      <div class=\"wave-bar\" style=\"animation-delay:0.2s;\"></div>\n")
                        sb.append("      <div class=\"wave-bar\" style=\"animation-delay:0.4s;\"></div>\n")
                        sb.append("      <div class=\"wave-bar\" style=\"animation-delay:0.15s;\"></div>\n")
                        sb.append("    </div>\n")
                        sb.append("  </div>\n")

                        if (audioSrc.isNotBlank()) {
                            sb.append("  <audio id=\"$playerId\" src=\"$audioSrc\" preload=\"metadata\"></audio>\n")
                            sb.append("  <div class=\"audio-controls\">\n")
                            sb.append("    <button class=\"play-btn\" onclick=\"toggleAudio('$playerId', this)\">▶</button>\n")
                            sb.append("    <input type=\"range\" class=\"scrubber\" id=\"prog_$playerId\" value=\"0\" min=\"0\" max=\"100\" onchange=\"seekAudio('$playerId', this.value)\">\n")
                            sb.append("    <span class=\"time-label\" id=\"time_$playerId\">00:00</span>\n")
                            sb.append("  </div>\n")
                        } else {
                            sb.append("  <div style=\"font-size:0.8rem; color:#94a3b8;\">Áudio não disponível localmente.</div>\n")
                        }
                        sb.append("</div>\n")
                    }
                }
            }
        }
        appendHtmlBlocks(blocks, 0)

        // Script for interactive audio player
        sb.append("<script>\n")
        sb.append("function toggleAudio(id, btn) {\n")
        sb.append("  var a = document.getElementById(id);\n")
        sb.append("  if (a.paused) { a.play(); btn.innerText = '⏸'; } else { a.pause(); btn.innerText = '▶'; }\n")
        sb.append("}\n")
        sb.append("function seekAudio(id, val) {\n")
        sb.append("  var a = document.getElementById(id);\n")
        sb.append("  if (a.duration) { a.currentTime = (val / 100) * a.duration; }\n")
        sb.append("}\n")
        sb.append("document.querySelectorAll('audio').forEach(function(a) {\n")
        sb.append("  var id = a.id;\n")
        sb.append("  var prog = document.getElementById('prog_' + id);\n")
        sb.append("  var time = document.getElementById('time_' + id);\n")
        sb.append("  a.addEventListener('timeupdate', function() {\n")
        sb.append("    if (a.duration) {\n")
        sb.append("      prog.value = (a.currentTime / a.duration) * 100;\n")
        sb.append("      var m = Math.floor(a.currentTime / 60);\n")
        sb.append("      var s = Math.floor(a.currentTime % 60);\n")
        sb.append("      time.innerText = (m < 10 ? '0' + m : m) + ':' + (s < 10 ? '0' + s : s);\n")
        sb.append("    }\n")
        sb.append("  });\n")
        sb.append("  a.addEventListener('ended', function() {\n")
        sb.append("    prog.value = 0;\n")
        sb.append("    var btn = a.parentElement.querySelector('.play-btn');\n")
        sb.append("    if (btn) btn.innerText = '▶';\n")
        sb.append("  });\n")
        sb.append("});\n")
        sb.append("</script>\n")

        sb.append("<div class=\"footer\">Citra • Produtividade, Foco &amp; Hábitos</div>\n")
        sb.append("</div>\n</body>\n</html>")
        return sb.toString()
    }

    /**
     * Synthesizes a beautiful graphical note card as a PNG image for sharing.
     * Incorporates theme colors and renders full embedded images.
     */
    fun shareAsImage(
        context: Context,
        noteTitle: String,
        noteCategory: String,
        blocks: List<VisualBlock>,
        themeColor: Int = Color.parseColor("#FF6F00")
    ): Uri {
        val width = 840
        val padding = 44f
        val contentWidth = (width - (padding * 2)).toInt()

        val titlePaint = TextPaint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 34f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val metaPaint = TextPaint().apply {
            color = themeColor
            textSize = 15f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val bodyPaint = TextPaint().apply {
            color = Color.parseColor("#334155")
            textSize = 20f
            isAntiAlias = true
        }
        val checkedPaint = TextPaint().apply {
            color = Color.parseColor("#94A3B8")
            textSize = 20f
            isAntiAlias = true
        }
        val italicPaint = TextPaint().apply {
            color = Color.parseColor("#475569")
            textSize = 20f
            textSkewX = -0.22f
            isAntiAlias = true
        }
        val codeTextPaint = TextPaint().apply {
            color = Color.parseColor("#F8FAFC")
            textSize = 16f
            typeface = Typeface.MONOSPACE
            isAntiAlias = true
        }
        val headerTextPaint = TextPaint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 16f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val cellTextPaint = TextPaint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 15f
            isAntiAlias = true
        }

        fun getHeadingPaint(level: Int): TextPaint = TextPaint().apply {
            color = if (level <= 2) themeColor else Color.parseColor("#0F172A")
            textSize = when (level) {
                1 -> 28f
                2 -> 24f
                3 -> 21f
                else -> 18f
            }
            isFakeBoldText = true
            isAntiAlias = true
        }

        val loadedBitmaps = mutableMapOf<String, Bitmap?>()
        for (b in blocks) {
            if (b is ImageBlock && b.url.isNotBlank() && !loadedBitmaps.containsKey(b.url)) {
                loadedBitmaps[b.url] = loadBitmapFromUrl(context, b.url)
            }
        }

        val titleLayout = createStaticLayout(noteTitle.ifBlank { "Sem Título" }, titlePaint, contentWidth)

        // Pass 1: Measure EXACT vertical height without trailing dead space
        var measuredHeight = titleLayout.height + 10f + 32f + 24f

        for (block in blocks) {
            when (block) {
                is TextBlock -> {
                    if (block.text.isNotBlank()) {
                        val layout = createStaticLayout(block.text, bodyPaint, contentWidth)
                        measuredHeight += layout.height + 14f
                    } else {
                        measuredHeight += 12f
                    }
                }
                is HeadingBlock -> {
                    val hPaint = getHeadingPaint(block.level)
                    val layout = createStaticLayout(block.text.ifBlank { " " }, hPaint, contentWidth)
                    measuredHeight += layout.height + 18f
                }
                is ChecklistBlock -> {
                    val p = if (block.isChecked) checkedPaint else bodyPaint
                    val layout = createStaticLayout(block.text.ifBlank { " " }, p, contentWidth - 36)
                    measuredHeight += maxOf(28f, layout.height.toFloat()) + 10f
                }
                is BulletBlock -> {
                    val layout = createStaticLayout(block.text.ifBlank { " " }, bodyPaint, contentWidth - 28)
                    measuredHeight += maxOf(26f, layout.height.toFloat()) + 10f
                }
                is NumberedBlock -> {
                    val layout = createStaticLayout(block.text.ifBlank { " " }, bodyPaint, contentWidth - 36)
                    measuredHeight += maxOf(26f, layout.height.toFloat()) + 10f
                }
                is QuoteBlock -> {
                    val layout = createStaticLayout(block.text.ifBlank { " " }, italicPaint, contentWidth - 24)
                    measuredHeight += maxOf(32f, layout.height.toFloat()) + 16f
                }
                is CodeBlock -> {
                    val highlightedCode = formatCodeSpannable(block.code, block.language)
                    val layout = createStaticLayout(highlightedCode, codeTextPaint, contentWidth - 32)
                    measuredHeight += layout.height + 24f + 14f
                }
                is ImageBlock -> {
                    val bmp = loadedBitmaps[block.url]
                    if (bmp != null && bmp.width > 0) {
                        val hasSide = block.widthPercent < 100 && (block.alignment == "left" || block.alignment == "right") && block.sideText.isNotBlank()
                        if (hasSide) {
                            val imgFraction = (block.widthPercent / 100f).coerceIn(0.25f, 0.75f)
                            val gap = 16f
                            val totalAvailable = contentWidth - gap
                            val imgW = totalAvailable * imgFraction
                            val textW = totalAvailable * (1f - imgFraction)
                            val scale = imgW / bmp.width.toFloat()
                            val drawH = bmp.height * scale
                            val textLayout = createStaticLayout(block.sideText, bodyPaint, textW.toInt().coerceAtLeast(60))
                            measuredHeight += maxOf(drawH, textLayout.height.toFloat()) + 18f
                        } else {
                            val maxW = (contentWidth.toFloat() * (block.widthPercent.toFloat() / 100f)).coerceIn(100f, contentWidth.toFloat())
                            val scale = maxW / bmp.width.toFloat()
                            val drawH = bmp.height * scale
                            measuredHeight += drawH + 18f
                        }
                    } else {
                        measuredHeight += 28f
                    }
                }
                is CalloutBlock -> {
                    val layout = createStaticLayout(block.text.ifBlank { " " }, bodyPaint, contentWidth - 32)
                    measuredHeight += layout.height + 28f + 14f
                }
                is TableBlock -> {
                    val colWeights = block.headers.indices.map { i ->
                        val hLen = cleanTextLen(block.headers.getOrElse(i) { "" })
                        val maxRowLen = block.rows.maxOfOrNull { r -> cleanTextLen(r.getOrElse(i) { "" }) } ?: 0
                        maxOf(hLen, maxRowLen).coerceIn(4, 50)
                    }
                    val totalWeight = colWeights.sum().toFloat().coerceAtLeast(1f)
                    val rawColWidths = colWeights.map { w -> (contentWidth * (w / totalWeight)).coerceIn(70f, contentWidth * 0.75f) }
                    val scale = contentWidth.toFloat() / rawColWidths.sum().toFloat()
                    val colWidths = rawColWidths.map { it * scale }

                    var maxHRow = 24f
                    for ((i, h) in block.headers.withIndex()) {
                        val cellW = (colWidths.getOrElse(i) { contentWidth / maxOf(1, block.headers.size).toFloat() } - 16f).toInt().coerceAtLeast(30)
                        val l = createStaticLayout(formatSpannable(h.ifBlank { " " }, headerTextPaint.color, themeColor), headerTextPaint, cellW)
                        if (l.height > maxHRow) maxHRow = l.height.toFloat()
                    }
                    var totalTableH = maxHRow + 16f
                    for (row in block.rows) {
                        var maxCellH = 20f
                        for ((i, c) in row.withIndex()) {
                            val cellW = (colWidths.getOrElse(i) { contentWidth / maxOf(1, block.headers.size).toFloat() } - 16f).toInt().coerceAtLeast(30)
                            val l = createStaticLayout(formatSpannable(c.ifBlank { " " }, cellTextPaint.color, themeColor), cellTextPaint, cellW)
                            if (l.height > maxCellH) maxCellH = l.height.toFloat()
                        }
                        totalTableH += maxCellH + 14f
                    }
                    measuredHeight += totalTableH + 16f
                }
                is ToggleBlock -> {
                    val layout = createStaticLayout(block.title.ifBlank { " " }, bodyPaint, contentWidth - 28)
                    measuredHeight += layout.height + 14f
                }
                is AudioBlock -> {
                    measuredHeight += 68f + 14f
                }
                is MathBlock -> {
                    val rendered = LatexFormulaRenderer.renderFormulaToText(block.formula)
                    val layout = createStaticLayout(formatSpannable("$$ $rendered $$", italicPaint.color, themeColor), italicPaint, contentWidth - 32)
                    measuredHeight += layout.height + 28f + 14f
                }
                is DividerBlock -> {
                    measuredHeight += 24f
                }
                else -> {
                    measuredHeight += 14f
                }
            }
        }

        measuredHeight += 36f // Citra branding footer
        val exactFinalHeight = padding + 14f + measuredHeight + padding + 60f
        val minVerticalHeight = width * 1.15f // ensure vertical format
        val totalHeight = maxOf(exactFinalHeight, minVerticalHeight).toInt()
        val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Gradient Background
        val bgPaint = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, totalHeight.toFloat(), Color.parseColor("#FFFFFF"), Color.parseColor("#F8FAFC"), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), totalHeight.toFloat(), bgPaint)

        // Top accent bar in Theme Color
        val accentBarPaint = Paint().apply { color = themeColor }
        canvas.drawRect(0f, 0f, width.toFloat(), 14f, accentBarPaint)

        var y = padding + 14f

        canvas.save()
        canvas.translate(padding, y)
        titleLayout.draw(canvas)
        canvas.restore()
        y += titleLayout.height + 10f

        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())
        canvas.drawText("📁 $noteCategory   •   📅 $dateStr   •   🍊 Citra", padding, y + 14f, metaPaint)
        y += 32f

        val divPaint = Paint().apply { color = Color.parseColor("#E2E8F0"); strokeWidth = 2f }
        canvas.drawLine(padding, y, width - padding, y, divPaint)
        y += 24f

        for (block in blocks) {
            when (block) {
                is TextBlock -> {
                    if (block.text.isNotBlank()) {
                        val formatted = formatSpannable(block.text, bodyPaint.color, themeColor)
                        val layout = createStaticLayout(formatted, bodyPaint, contentWidth)
                        canvas.save()
                        canvas.translate(padding, y)
                        layout.draw(canvas)
                        canvas.restore()
                        y += layout.height + 14f
                    } else {
                        y += 12f
                    }
                }
                is HeadingBlock -> {
                    val hPaint = getHeadingPaint(block.level)
                    val formatted = formatSpannable(block.text.ifBlank { " " }, hPaint.color, themeColor, defaultBold = true)
                    val layout = createStaticLayout(formatted, hPaint, contentWidth)
                    canvas.save()
                    canvas.translate(padding, y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += layout.height + 18f
                }
                is ChecklistBlock -> {
                    val boxPaint = Paint().apply {
                        color = if (block.isChecked) themeColor else Color.parseColor("#94A3B8")
                        style = if (block.isChecked) Paint.Style.FILL else Paint.Style.STROKE
                        strokeWidth = 2f
                    }
                    val p = if (block.isChecked) checkedPaint else bodyPaint
                    val formatted = formatSpannable(block.text.ifBlank { " " }, p.color, themeColor)
                    val layout = createStaticLayout(formatted, p, contentWidth - 36)
                    val itemH = maxOf(28f, layout.height.toFloat())

                    canvas.drawRoundRect(RectF(padding, y + 4f, padding + 20f, y + 24f), 4f, 4f, boxPaint)
                    if (block.isChecked) {
                        val checkMarkPaint = Paint().apply {
                            color = Color.WHITE
                            strokeWidth = 2.5f
                            style = Paint.Style.STROKE
                            isAntiAlias = true
                        }
                        canvas.drawLine(padding + 4f, y + 14f, padding + 9f, y + 19f, checkMarkPaint)
                        canvas.drawLine(padding + 9f, y + 19f, padding + 16f, y + 8f, checkMarkPaint)
                    }

                    canvas.save()
                    canvas.translate(padding + 28f, y + 2f)
                    layout.draw(canvas)
                    canvas.restore()

                    if (block.isChecked) {
                        val strikePaint = Paint().apply {
                            color = Color.parseColor("#94A3B8")
                            strokeWidth = 2f
                        }
                        for (i in 0 until layout.lineCount) {
                            val lineY = y + 2f + layout.getLineBaseline(i) - 4f
                            val lineLeft = padding + 28f + layout.getLineLeft(i)
                            val lineRight = padding + 28f + layout.getLineRight(i)
                            canvas.drawLine(lineLeft, lineY, lineRight, lineY, strikePaint)
                        }
                    }
                    y += itemH + 10f
                }
                is BulletBlock -> {
                    val bDot = Paint().apply { color = themeColor; isAntiAlias = true }
                    val formatted = formatSpannable(block.text.ifBlank { " " }, bodyPaint.color, themeColor)
                    val layout = createStaticLayout(formatted, bodyPaint, contentWidth - 28)
                    val itemH = maxOf(26f, layout.height.toFloat())

                    canvas.drawCircle(padding + 8f, y + 12f, 4.5f, bDot)
                    canvas.save()
                    canvas.translate(padding + 22f, y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += itemH + 10f
                }
                is NumberedBlock -> {
                    val mPaint = TextPaint(bodyPaint).apply { color = themeColor; isFakeBoldText = true }
                    val formatted = formatSpannable(block.text.ifBlank { " " }, bodyPaint.color, themeColor)
                    val layout = createStaticLayout(formatted, bodyPaint, contentWidth - 40)
                    val itemH = maxOf(26f, layout.height.toFloat())

                    canvas.drawText(block.marker, padding + 4f, y + 18f, mPaint)
                    canvas.save()
                    canvas.translate(padding + 34f, y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += itemH + 10f
                }
                is QuoteBlock -> {
                    val formatted = formatSpannable(block.text.ifBlank { " " }, italicPaint.color, themeColor)
                    val layout = createStaticLayout(formatted, italicPaint, contentWidth - 24)
                    val itemH = maxOf(32f, layout.height.toFloat())
                    val qBar = Paint().apply { color = themeColor; strokeWidth = 4f }
                    canvas.drawLine(padding, y, padding, y + itemH, qBar)

                    canvas.save()
                    canvas.translate(padding + 16f, y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += itemH + 16f
                }
                is CodeBlock -> {
                    val highlightedCode = formatCodeSpannable(block.code, block.language)
                    val layout = createStaticLayout(highlightedCode, codeTextPaint, contentWidth - 32)
                    val boxH = layout.height + 24f
                    val cBg = Paint().apply { color = Color.parseColor("#0F172A"); isAntiAlias = true }
                    canvas.drawRoundRect(RectF(padding, y, width - padding, y + boxH), 10f, 10f, cBg)

                    canvas.save()
                    canvas.translate(padding + 16f, y + 12f)
                    layout.draw(canvas)
                    canvas.restore()
                    y += boxH + 14f
                }
                is ImageBlock -> {
                    val bmp = loadedBitmaps[block.url]
                    if (bmp != null) {
                        val hasSide = block.widthPercent < 100 && (block.alignment == "left" || block.alignment == "right") && block.sideText.isNotBlank()
                        if (hasSide) {
                            val imgFraction = (block.widthPercent / 100f).coerceIn(0.25f, 0.75f)
                            val gap = 16f
                            val totalAvailable = contentWidth - gap
                            val imgW = totalAvailable * imgFraction
                            val textW = totalAvailable * (1f - imgFraction)
                            val scale = imgW / bmp.width.toFloat()
                            val drawW = bmp.width * scale
                            val drawH = bmp.height * scale

                            val textLayout = createStaticLayout(block.sideText, bodyPaint, textW.toInt().coerceAtLeast(60))
                            val rowH = maxOf(drawH, textLayout.height.toFloat())

                            val (imgX, textX) = if (block.alignment == "left") {
                                Pair(padding, padding + imgW + gap)
                            } else {
                                Pair(padding + textW + gap, padding)
                            }

                            val rect = RectF(imgX, y, imgX + drawW, y + drawH)
                            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            canvas.drawBitmap(bmp, null, rect, p)

                            canvas.save()
                            canvas.translate(textX, y)
                            textLayout.draw(canvas)
                            canvas.restore()

                            y += rowH + 18f
                        } else {
                            val maxW = (contentWidth.toFloat() * (block.widthPercent.toFloat() / 100f)).coerceAtLeast(100f)
                            val scale = maxW / bmp.width.toFloat()
                            val drawW = bmp.width * scale
                            val drawH = bmp.height * scale

                            val drawX = when (block.alignment) {
                                "right" -> width - padding - drawW
                                "center" -> padding + ((contentWidth - drawW) / 2f)
                                else -> padding
                            }

                            val rect = RectF(drawX, y, drawX + drawW, y + drawH)
                            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            canvas.drawBitmap(bmp, null, rect, p)
                            y += drawH + 18f
                        }
                    }
                }
                is CalloutBlock -> {
                    val (bgColor, borderColor) = when (block.type) {
                        "tip" -> Pair(Color.parseColor("#ECFDF5"), Color.parseColor("#10B981"))
                        "warning" -> Pair(Color.parseColor("#FFFBEB"), Color.parseColor("#F59E0B"))
                        "important" -> Pair(Color.parseColor("#FEF2F2"), Color.parseColor("#EF4444"))
                        else -> Pair(Color.parseColor("#EFF6FF"), Color.parseColor("#3B82F6"))
                    }
                    val formatted = formatSpannable(block.text.ifBlank { " " }, bodyPaint.color, themeColor)
                    val layout = createStaticLayout(formatted, bodyPaint, contentWidth - 32)
                    val calloutH = layout.height + 30f
                    val cBg = Paint().apply { color = bgColor; isAntiAlias = true }
                    val cBorder = Paint().apply { color = borderColor; strokeWidth = 3f; style = Paint.Style.STROKE; isAntiAlias = true }

                    val rect = RectF(padding, y, width - padding, y + calloutH)
                    canvas.drawRoundRect(rect, 10f, 10f, cBg)
                    canvas.drawRoundRect(rect, 10f, 10f, cBorder)

                    canvas.save()
                    canvas.translate(padding + 16f, y + 14f)
                    layout.draw(canvas)
                    canvas.restore()
                    y += calloutH + 14f
                }
                is TableBlock -> {
                    val colCount = maxOf(1, block.headers.size)
                    val rawWidths = FloatArray(colCount) { 1f }
                    for (i in 0 until colCount) {
                        var maxLen = if (i < block.headers.size) cleanTextLen(block.headers[i]) else 0
                        for (r in block.rows) {
                            if (i < r.size) {
                                maxLen = maxOf(maxLen, cleanTextLen(r[i]))
                            }
                        }
                        rawWidths[i] = maxOf(4, maxLen).toFloat()
                    }
                    val totalWeight = rawWidths.sum().coerceAtLeast(1f)
                    val colWidths = FloatArray(colCount) { i ->
                        (rawWidths[i] / totalWeight) * contentWidth.toFloat()
                    }

                    val tBorder = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 1.5f; style = Paint.Style.STROKE }
                    val hBg = Paint().apply { color = Color.parseColor("#F1F5F9") }

                    // Header row with wrapped text and rich formatting
                    var maxHeaderH = 24f
                    val headerLayouts = block.headers.mapIndexed { i, h ->
                        val cellW = (colWidths[i] - 16f).toInt().coerceAtLeast(24)
                        val formatted = formatSpannable(h.ifBlank { " " }, headerTextPaint.color, themeColor, defaultBold = true)
                        val l = createStaticLayout(formatted, headerTextPaint, cellW)
                        if (l.height > maxHeaderH) maxHeaderH = l.height.toFloat()
                        l
                    }
                    val headerRowH = maxHeaderH + 16f
                    canvas.drawRect(padding, y, width - padding, y + headerRowH, hBg)
                    canvas.drawRect(padding, y, width - padding, y + headerRowH, tBorder)

                    var currColX = padding
                    headerLayouts.forEachIndexed { i, l ->
                        val w = colWidths[i]
                        canvas.save()
                        canvas.translate(currColX + 8f, y + 8f)
                        l.draw(canvas)
                        canvas.restore()
                        if (i > 0) {
                            canvas.drawLine(currColX, y, currColX, y + headerRowH, tBorder)
                        }
                        currColX += w
                    }
                    y += headerRowH

                    // Data rows with wrapped text and rich formatting
                    val altRowBg = Paint().apply { color = Color.parseColor("#F8FAFC") }
                    block.rows.forEachIndexed { rowIndex, row ->
                        var maxCellH = 20f
                        val cellLayouts = (0 until colCount).map { i ->
                            val c = if (i < row.size) row[i] else ""
                            val cellW = (colWidths[i] - 16f).toInt().coerceAtLeast(24)
                            val formatted = formatSpannable(c.ifBlank { " " }, cellTextPaint.color, themeColor)
                            val l = createStaticLayout(formatted, cellTextPaint, cellW)
                            if (l.height > maxCellH) maxCellH = l.height.toFloat()
                            l
                        }
                        val rowH = maxCellH + 14f
                        if (rowIndex % 2 == 1) {
                            canvas.drawRect(padding, y, width - padding, y + rowH, altRowBg)
                        }
                        canvas.drawRect(padding, y, width - padding, y + rowH, tBorder)

                        currColX = padding
                        cellLayouts.forEachIndexed { i, l ->
                            val w = colWidths[i]
                            canvas.save()
                            canvas.translate(currColX + 8f, y + 7f)
                            l.draw(canvas)
                            canvas.restore()
                            if (i > 0) {
                                canvas.drawLine(currColX, y, currColX, y + rowH, tBorder)
                            }
                            currColX += w
                        }
                        y += rowH
                    }
                    y += 16f
                }
                is ToggleBlock -> {
                    val formatted = formatSpannable(block.title.ifBlank { " " }, bodyPaint.color, themeColor)
                    val layout = createStaticLayout(formatted, bodyPaint, contentWidth - 28)
                    val tPaint = Paint().apply { color = themeColor; isAntiAlias = true }
                    canvas.drawText("▶", padding, y + 18f, tPaint)
                    canvas.save()
                    canvas.translate(padding + 22f, y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += layout.height + 14f
                }
                is AudioBlock -> {
                    val cardH = 68f
                    val cardBg = Paint().apply { color = Color.parseColor("#1E293B"); isAntiAlias = true }
                    val cardBorder = Paint().apply { color = themeColor; strokeWidth = 2f; style = Paint.Style.STROKE; isAntiAlias = true }
                    val rect = RectF(padding, y, width - padding, y + cardH)
                    canvas.drawRoundRect(rect, 14f, 14f, cardBg)
                    canvas.drawRoundRect(rect, 14f, 14f, cardBorder)

                    // Vinyl circle
                    val vinylPaint = Paint().apply { color = Color.parseColor("#0F172A"); isAntiAlias = true }
                    canvas.drawCircle(padding + 34f, y + 34f, 20f, vinylPaint)
                    val noteEmojiPaint = Paint().apply { textSize = 16f; isAntiAlias = true }
                    canvas.drawText("🎵", padding + 24f, y + 40f, noteEmojiPaint)

                    // Text
                    val aTitlePaint = TextPaint().apply { color = Color.WHITE; textSize = 17f; isFakeBoldText = true; isAntiAlias = true }
                    val aSubPaint = TextPaint().apply { color = Color.parseColor("#94A3B8"); textSize = 12f; isAntiAlias = true }
                    canvas.drawText(block.title.ifBlank { "Áudio Incorporado" }.take(35), padding + 66f, y + 30f, aTitlePaint)
                    canvas.drawText("Áudio Citra • Reproduzível no app e HTML", padding + 66f, y + 48f, aSubPaint)

                    y += cardH + 14f
                }
                is MathBlock -> {
                    val rendered = LatexFormulaRenderer.renderFormulaToText(block.formula)
                    val formatted = formatSpannable("$$ " + rendered + " $$", italicPaint.color, themeColor)
                    val layout = createStaticLayout(formatted, italicPaint, contentWidth - 32, alignment = Layout.Alignment.ALIGN_CENTER)
                    val boxH = layout.height + 24f
                    val mBg = Paint().apply { color = Color.parseColor("#F8FAFC"); isAntiAlias = true }
                    val mBorder = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 1.5f; style = Paint.Style.STROKE; isAntiAlias = true; pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f) }
                    val rect = RectF(padding, y, width - padding, y + boxH)
                    canvas.drawRoundRect(rect, 10f, 10f, mBg)
                    canvas.drawRoundRect(rect, 10f, 10f, mBorder)

                    canvas.save()
                    canvas.translate(padding + 16f, y + 12f)
                    layout.draw(canvas)
                    canvas.restore()
                    y += boxH + 14f
                }
                is DividerBlock -> {
                    val linePaint = Paint().apply { color = Color.parseColor("#E2E8F0"); strokeWidth = 2f }
                    canvas.drawLine(padding, y + 10f, width - padding, y + 10f, linePaint)
                    y += 24f
                }
                else -> y += 12f
            }
        }

        // Citra Footer Branding
        val footerPaint = TextPaint().apply {
            color = Color.parseColor("#94A3B8")
            textSize = 13f
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("🍊 Citra • Gestão Inteligente & Hábitos", width / 2f, y + 20f, footerPaint)

        // Eliminate trailing empty space by trimming bitmap to exact content height
        val finalBottomY = (y + 40f).toInt().coerceIn(minOf(200, bitmap.height), bitmap.height)
        val finalBitmap = if (finalBottomY < bitmap.height) {
            Bitmap.createBitmap(bitmap, 0, 0, width, finalBottomY)
        } else {
            bitmap
        }

        val file = File(getExportDir(context), "${sanitizeFilename(noteTitle)}.png")
        FileOutputStream(file).use { stream ->
            finalBitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)
            stream.flush()
        }
        if (finalBitmap != bitmap) {
            finalBitmap.recycle()
        }
        bitmap.recycle()

        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun exportToTxt(noteTitle: String, noteCategory: String, blocks: List<VisualBlock>): String {
        val sb = StringBuilder()
        sb.append("=====================================\n")
        sb.append(noteTitle.ifBlank { "Sem Título" }).append("\n")
        sb.append("Categoria: ").append(noteCategory).append("\n")
        sb.append("=====================================\n\n")

        for (block in blocks) {
            when (block) {
                is HeadingBlock -> sb.append("#".repeat(block.level)).append(" ").append(block.text).append("\n\n")
                is TextBlock -> sb.append(block.text).append("\n\n")
                is ChecklistBlock -> {
                    val mark = if (block.isChecked) "[X]" else "[ ]"
                    sb.append("  ").append(mark).append(" ").append(block.text).append("\n")
                }
                is BulletBlock -> sb.append("  • ").append(block.text).append("\n")
                is NumberedBlock -> sb.append("  ").append(block.marker).append(" ").append(block.text).append("\n")
                is QuoteBlock -> sb.append("  > ").append(block.text).append("\n\n")
                is CodeBlock -> sb.append("[CÓDIGO - ").append(block.language.uppercase()).append("]\n").append(block.code).append("\n\n")
                is MathBlock -> sb.append("[MATH: ").append(block.formula).append("]\n\n")
                is TableBlock -> {
                    sb.append("| ").append(block.headers.joinToString(" | ")).append(" |\n")
                    for (row in block.rows) {
                        sb.append("| ").append(row.joinToString(" | ")).append(" |\n")
                    }
                    sb.append("\n")
                }
                is CalloutBlock -> sb.append("[AVISO - ").append(block.type.uppercase()).append("]: ").append(block.text).append("\n\n")
                is ToggleBlock -> sb.append("▼ ").append(block.title).append("\n   ").append(block.content).append("\n\n")
                is DividerBlock -> sb.append("-------------------------------------\n\n")
                is PageBreakBlock -> sb.append("\n\n")
                is ImageBlock -> sb.append("[IMAGEM: ").append(block.alt).append("]\n\n")
                is AudioBlock -> sb.append("[ÁUDIO: ").append(block.title).append("]\n\n")
            }
        }
        return sb.toString().trimEnd()
    }

    fun exportToMdFile(context: Context, noteTitle: String, blocks: List<VisualBlock>): Uri {
        val md = SmoothMarkdownConverter.blocksToMarkdown(blocks)
        val file = File(getExportDir(context), "${sanitizeFilename(noteTitle)}.md")
        file.writeText(md, Charsets.UTF_8)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun exportToTxtFile(context: Context, noteTitle: String, noteCategory: String, blocks: List<VisualBlock>): Uri {
        val txt = exportToTxt(noteTitle, noteCategory, blocks)
        val file = File(getExportDir(context), "${sanitizeFilename(noteTitle)}.txt")
        file.writeText(txt, Charsets.UTF_8)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    /**
     * Streams HTML export directly to disk using chunked buffered writing and Base64OutputStream,
     * preventing OutOfMemoryError when exporting notes with long/heavy audio files (e.g. 20 MB+).
     */
    fun exportToHtmlFile(
        context: Context,
        noteTitle: String,
        noteCategory: String,
        blocks: List<VisualBlock>,
        themeColor: Int = Color.parseColor("#FF6F00")
    ): Uri {
        val file = File(getExportDir(context), "${sanitizeFilename(noteTitle)}.html")
        streamNoteToHtmlFile(context, file, noteTitle, noteCategory, blocks, themeColor)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun streamNoteToHtmlFile(
        context: Context,
        destFile: File,
        noteTitle: String,
        noteCategory: String,
        blocks: List<VisualBlock>,
        themeColor: Int
    ) {
        val themeHex = colorToHex(themeColor)
        val title = noteTitle.ifBlank { "Sem Título" }
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())

        FileOutputStream(destFile).use { fos ->
            val out = java.io.BufferedOutputStream(fos, 32768)
            val writer = java.io.BufferedWriter(java.io.OutputStreamWriter(out, Charsets.UTF_8), 32768)

            writer.write("<!DOCTYPE html>\n<html lang=\"pt-BR\">\n<head>\n")
            writer.write("<meta charset=\"utf-8\">\n")
            writer.write("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n")
            writer.write("<title>${escapeHtml(title)} - Citra</title>\n")
            writer.write("<style>\n")
            writer.write("*, *::before, *::after { box-sizing: border-box; }\n")
            writer.write("html, body { max-width: 100%; overflow-x: hidden; }\n")
            writer.write(":root { --primary: #$themeHex; --primary-light: #$themeHex" + "1A; --primary-dark: #$themeHex; }\n")
            writer.write("body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; line-height: 1.6; color: #1e293b; max-width: 720px; margin: 16px auto; padding: 0 12px; background: #f8fafc; overflow-wrap: anywhere; word-break: break-word; }\n")
            writer.write(".card { background: #ffffff; padding: 24px; border-radius: 16px; box-shadow: 0 8px 24px rgba(0,0,0,0.06); border: 1px solid #e2e8f0; width: 100%; overflow: hidden; }\n")
            writer.write("h1 { color: #0f172a; border-bottom: 3px solid var(--primary); padding-bottom: 10px; margin-top: 0; font-size: 1.65rem; word-break: break-word; }\n")
            writer.write("h2, h3, h4, p, li, blockquote, summary { overflow-wrap: anywhere; }\n")
            writer.write(".meta { color: #64748b; font-size: 0.85rem; margin-bottom: 20px; display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }\n")
            writer.write(".badge { background: var(--primary-light); color: var(--primary); padding: 4px 10px; border-radius: 12px; font-weight: bold; font-size: 0.8rem; border: 1px solid var(--primary); }\n")
            writer.write("blockquote { border-left: 4px solid var(--primary); margin: 14px 0; padding: 10px 16px; background: var(--primary-light); border-radius: 0 10px 10px 0; color: #334155; }\n")
            writer.write("pre { background: #0f172a; color: #f8fafc; padding: 14px; border-radius: 12px; overflow-x: auto; max-width: 100%; font-family: monospace; font-size: 0.86rem; }\n")
            writer.write(".table-wrap { width: 100%; overflow-x: auto; -webkit-overflow-scrolling: touch; margin: 16px 0; border-radius: 8px; border: 1px solid #cbd5e1; }\n")
            writer.write("table { width: 100%; border-collapse: collapse; margin: 0; min-width: 100%; }\n")
            writer.write("th, td { border: 1px solid #cbd5e1; padding: 8px 12px; text-align: left; vertical-align: top; }\n")
            writer.write("th { background: #f1f5f9; border-bottom: 2px solid var(--primary); font-weight: bold; }\n")
            writer.write(".callout { padding: 12px 14px; border-radius: 12px; margin: 14px 0; border-left: 5px solid; }\n")
            writer.write(".callout-info { background: #eff6ff; border-color: var(--primary); color: #1e3a8a; }\n")
            writer.write(".callout-tip { background: #ecfdf5; border-color: #10b981; color: #064e3b; }\n")
            writer.write(".callout-warning { background: #fffbeb; border-color: #f59e0b; color: #78350f; }\n")
            writer.write(".callout-important { background: #fef2f2; border-color: #ef4444; color: #7f1d1d; }\n")
            writer.write(".checklist-item { display: flex; align-items: flex-start; gap: 10px; margin: 8px 0; }\n")
            writer.write(".checked { text-decoration: line-through; color: #94a3b8; }\n")
            writer.write("details { background: #f1f5f9; padding: 12px 14px; border-radius: 10px; margin: 12px 0; border-left: 3px solid var(--primary); }\n")
            writer.write("summary { font-weight: bold; cursor: pointer; color: #0f172a; }\n")
            writer.write(".math { background: #f8fafc; font-family: 'Times New Roman', serif; font-size: 1.08rem; padding: 12px; border-radius: 10px; border: 1px dashed #cbd5e1; text-align: center; overflow-x: auto; max-width: 100%; }\n")
            writer.write("img.note-img { max-width: 100%; height: auto; border-radius: 12px; box-shadow: 0 4px 14px rgba(0,0,0,0.08); margin: 8px 0; display: block; }\n")
            writer.write(".media-side { display: flex; align-items: flex-start; gap: 14px; margin: 14px 0; }\n")
            writer.write(".media-side.align-right { flex-direction: row-reverse; }\n")
            writer.write(".media-side-img { flex-shrink: 0; max-width: 100%; }\n")
            writer.write(".media-side-text { flex: 1 1 0%; min-width: 0; font-size: 0.94rem; line-height: 1.55; color: #1e293b; overflow-wrap: anywhere; }\n")

            // Advanced Interactive Audio Player Styles
            writer.write("/* Advanced Citra Audio Player Art */\n")
            writer.write(".citra-audio-card { background: linear-gradient(135deg, #1e293b 0%, #0f172a 100%); color: #f8fafc; padding: 16px; border-radius: 16px; margin: 16px 0; border: 1px solid var(--primary); box-shadow: 0 8px 20px rgba(0,0,0,0.14); display: flex; flex-direction: column; gap: 12px; width: 100%; }\n")
            writer.write(".audio-header { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }\n")
            writer.write(".audio-title-group { display: flex; align-items: center; gap: 10px; min-width: 0; flex: 1; }\n")
            writer.write(".vinyl-art { width: 44px; height: 44px; min-width: 44px; border-radius: 50%; background: radial-gradient(circle, #334155 35%, #0f172a 70%); border: 2px solid var(--primary); display: flex; align-items: center; justify-content: center; box-shadow: 0 0 10px var(--primary); }\n")
            writer.write(".wave-bars { display: flex; align-items: flex-end; gap: 3px; height: 24px; }\n")
            writer.write(".wave-bar { width: 4px; border-radius: 2px; background: var(--primary); animation: waveAnim 1.2s infinite ease-in-out; }\n")
            writer.write("@keyframes waveAnim { 0%, 100% { height: 6px; } 50% { height: 22px; } }\n")
            writer.write(".audio-controls { display: flex; align-items: center; gap: 10px; width: 100%; }\n")
            writer.write(".play-btn { width: 40px; height: 40px; min-width: 40px; border-radius: 50%; border: none; background: var(--primary); color: white; cursor: pointer; font-size: 16px; display: flex; align-items: center; justify-content: center; transition: transform 0.2s; }\n")
            writer.write(".play-btn:hover { transform: scale(1.08); }\n")
            writer.write(".scrubber { flex: 1; min-width: 0; accent-color: var(--primary); height: 6px; border-radius: 3px; cursor: pointer; }\n")
            writer.write(".time-label { font-size: 0.78rem; font-family: monospace; color: #94a3b8; min-width: 54px; text-align: right; }\n")
            writer.write(".footer { margin-top: 32px; text-align: center; font-size: 0.8rem; color: #94a3b8; }\n")
            writer.write("@media (max-width: 640px) {\n")
            writer.write("  body { margin: 8px auto; padding: 0 8px; font-size: 0.94rem; }\n")
            writer.write("  .card { padding: 14px 12px; border-radius: 14px; }\n")
            writer.write("  h1 { font-size: 1.38rem; }\n")
            writer.write("  th, td { padding: 7px 9px; font-size: 0.86rem; }\n")
            writer.write("  details { padding: 10px 12px; }\n")
            writer.write("  .citra-audio-card { padding: 14px; border-radius: 14px; }\n")
            writer.write("  .media-side, .media-side.align-right { flex-direction: column !important; }\n")
            writer.write("  .media-side-img, .media-side-text { width: 100% !important; }\n")
            writer.write("  img.note-img { width: 100% !important; height: auto !important; }\n")
            writer.write("}\n")
            writer.write("</style>\n</head>\n<body>\n<div class=\"card\">\n")
            writer.write("<h1>${escapeHtml(title)}</h1>\n")
            writer.write("<div class=\"meta\"><span class=\"badge\">$noteCategory</span><span>Exportado em $dateStr</span><span>Citra</span></div>\n")

            var audioIndex = 0
            fun writeHtmlBlocks(subBlocks: List<VisualBlock>, depth: Int = 0) {
                for (block in subBlocks) {
                    when (block) {
                        is HeadingBlock -> writer.write("<h${block.level}>${renderInlineHtml(block.text, themeHex)}</h${block.level}>\n")
                        is TextBlock -> if (block.text.isNotBlank()) writer.write("<p>${renderInlineHtml(block.text, themeHex)}</p>\n")
                        is ChecklistBlock -> {
                            val chk = if (block.isChecked) "checked" else ""
                            val cls = if (block.isChecked) "checked" else ""
                            writer.write("<div class=\"checklist-item\" style=\"margin-left:12px;\"><input type=\"checkbox\" $chk disabled style=\"accent-color:var(--primary); flex-shrink:0;\"><span class=\"$cls\">${renderInlineHtml(block.text, themeHex)}</span></div>\n")
                        }
                        is BulletBlock -> writer.write("<ul style=\"margin-left:14px; padding-left:14px;\"><li>${renderInlineHtml(block.text, themeHex)}</li></ul>\n")
                        is NumberedBlock -> writer.write("<div style=\"margin:6px 0 6px 14px;\"><strong style=\"color:var(--primary); margin-right:6px;\">${escapeHtml(block.marker)}</strong>${renderInlineHtml(block.text, themeHex)}</div>\n")
                        is QuoteBlock -> writer.write("<blockquote>${renderInlineHtml(block.text, themeHex)}</blockquote>\n")
                        is CodeBlock -> writer.write("<pre><code class=\"language-${escapeHtml(block.language)}\">${renderCodeHtml(block.code, block.language)}</code></pre>\n")
                        is MathBlock -> writer.write("<div class=\"math\">${escapeHtml(LatexFormulaRenderer.renderFormulaToText(block.formula))}</div>\n")
                        is TableBlock -> {
                            writer.write("<div class=\"table-wrap\"><table><thead><tr>")
                            for (h in block.headers) writer.write("<th>${renderInlineHtml(h, themeHex)}</th>")
                            writer.write("</tr></thead><tbody>\n")
                            for (row in block.rows) {
                                writer.write("<tr>")
                                for (c in row) writer.write("<td>${renderInlineHtml(c, themeHex)}</td>")
                                writer.write("</tr>\n")
                            }
                            writer.write("</tbody></table></div>\n")
                        }
                        is CalloutBlock -> writer.write("<div class=\"callout callout-${block.type}\"><strong>${block.type.uppercase()}:</strong> ${renderInlineHtml(block.text, themeHex)}</div>\n")
                        is ToggleBlock -> {
                            writer.write("<details open><summary>${escapeHtml(block.title)}</summary>\n")
                            if (depth < 3 && block.content.isNotBlank()) {
                                writer.write("<div style=\"margin-top:8px;\">\n")
                                writeHtmlBlocks(SmoothMarkdownConverter.markdownToBlocks(block.content), depth + 1)
                                writer.write("</div>\n")
                            } else if (block.content.isNotBlank()) {
                                writer.write("<p>${renderInlineHtml(block.content, themeHex)}</p>")
                            }
                            writer.write("</details>\n")
                        }
                        is DividerBlock -> writer.write("<hr style=\"border:none; border-top: 2px solid var(--primary); margin: 20px 0;\">\n")
                        is PageBreakBlock -> writer.write("<div style=\"page-break-after: always; break-after: page; height: 0; margin: 0; padding: 0;\"></div>\n")

                        is ImageBlock -> {
                            val bmp = loadBitmapFromUrl(context, block.url)
                            if (bmp != null) {
                                val hasSide = block.widthPercent < 100 && (block.alignment == "left" || block.alignment == "right") && block.sideText.isNotBlank()
                                if (hasSide) {
                                    val alignClass = if (block.alignment == "right") " align-right" else ""
                                    val imgPercent = block.widthPercent.coerceIn(25, 75)
                                    val textPercent = 100 - imgPercent
                                    writer.write("<div class=\"media-side$alignClass\">\n")
                                    writer.write("  <div class=\"media-side-img\" style=\"width:$imgPercent%;\">\n")
                                    writer.write("    <img class=\"note-img\" src=\"data:image/jpeg;base64,")
                                    writer.flush()
                                    val nonClosing = object : java.io.FilterOutputStream(out) { override fun close() { flush() } }
                                    val b64Out = android.util.Base64OutputStream(nonClosing, android.util.Base64.NO_WRAP)
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, b64Out)
                                    b64Out.close()
                                    writer.write("\" alt=\"${escapeHtml(block.alt)}\" style=\"width:100%; border-radius:8px;\">\n")
                                    writer.write("  </div>\n")
                                    writer.write("  <div class=\"media-side-text\" style=\"width:$textPercent%;\">\n")
                                    writer.write("    ${renderInlineHtml(block.sideText.replace("\n", "<br>"), themeHex)}\n")
                                    writer.write("  </div>\n")
                                    writer.write("</div>\n")
                                } else {
                                    writer.write("<div style=\"text-align:${block.alignment}; margin:14px 0;\">\n")
                                    writer.write("  <img class=\"note-img\" src=\"data:image/jpeg;base64,")
                                    writer.flush()
                                    val nonClosing = object : java.io.FilterOutputStream(out) { override fun close() { flush() } }
                                    val b64Out = android.util.Base64OutputStream(nonClosing, android.util.Base64.NO_WRAP)
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, b64Out)
                                    b64Out.close()
                                    writer.write("\" alt=\"${escapeHtml(block.alt)}\" style=\"width:${block.widthPercent}%; display:inline-block;\">\n")
                                    writer.write("</div>\n")
                                }
                            } else if (block.url.startsWith("http://") || block.url.startsWith("https://")) {
                                writer.write("<div style=\"text-align:${block.alignment}; margin:14px 0;\">\n")
                                writer.write("  <img class=\"note-img\" src=\"${escapeHtml(block.url)}\" alt=\"${escapeHtml(block.alt)}\" style=\"width:${block.widthPercent}%; display:inline-block;\">\n")
                                writer.write("</div>\n")
                            } else {
                                writer.write("<p style=\"color:#64748b; font-style:italic;\">[Imagem: ${escapeHtml(block.alt)}]</p>\n")
                            }
                        }

                        is AudioBlock -> {
                            audioIndex++
                            val playerId = "citra_audio_$audioIndex"
                            val mime = when {
                                block.url.endsWith(".mp3", ignoreCase = true) -> "audio/mpeg"
                                block.url.endsWith(".wav", ignoreCase = true) -> "audio/wav"
                                block.url.endsWith(".ogg", ignoreCase = true) -> "audio/ogg"
                                else -> "audio/mp4"
                            }

                            writer.write("<div class=\"citra-audio-card\">\n")
                            writer.write("  <div class=\"audio-header\">\n")
                            writer.write("    <div class=\"audio-title-group\">\n")
                            writer.write("      <div class=\"vinyl-art\">🎵</div>\n")
                            writer.write("      <div style=\"min-width:0;\">\n")
                            writer.write("        <strong style=\"color:#f8fafc;\">${escapeHtml(block.title)}</strong>\n")
                            writer.write("        <div style=\"font-size:0.75rem; color:#94a3b8;\">Áudio Incorporado Citra</div>\n")
                            writer.write("      </div>\n")
                            writer.write("    </div>\n")
                            writer.write("    <div class=\"wave-bars\">\n")
                            writer.write("      <div class=\"wave-bar\" style=\"animation-delay:0.1s;\"></div>\n")
                            writer.write("      <div class=\"wave-bar\" style=\"animation-delay:0.3s;\"></div>\n")
                            writer.write("      <div class=\"wave-bar\" style=\"animation-delay:0.2s;\"></div>\n")
                            writer.write("      <div class=\"wave-bar\" style=\"animation-delay:0.4s;\"></div>\n")
                            writer.write("      <div class=\"wave-bar\" style=\"animation-delay:0.15s;\"></div>\n")
                            writer.write("    </div>\n")
                            writer.write("  </div>\n")

                            val audioInputStream: java.io.InputStream? = try {
                                if (block.url.startsWith("content://") || block.url.startsWith("file://")) {
                                    context.contentResolver.openInputStream(Uri.parse(block.url))
                                } else {
                                    val f = File(block.url)
                                    if (f.exists()) java.io.FileInputStream(f) else null
                                }
                            } catch (_: Exception) {
                                null
                            }

                            if (audioInputStream != null) {
                                writer.write("  <audio id=\"$playerId\" src=\"data:$mime;base64,")
                                writer.flush()
                                val nonClosing = object : java.io.FilterOutputStream(out) { override fun close() { flush() } }
                                val b64Out = android.util.Base64OutputStream(nonClosing, android.util.Base64.NO_WRAP)
                                val buf = ByteArray(16384)
                                var readBytes: Int
                                audioInputStream.use { input ->
                                    while (input.read(buf).also { readBytes = it } != -1) {
                                        b64Out.write(buf, 0, readBytes)
                                    }
                                    b64Out.flush()
                                }
                                b64Out.close()
                                writer.write("\" preload=\"metadata\"></audio>\n")
                            } else if (block.url.startsWith("http://") || block.url.startsWith("https://")) {
                                writer.write("  <audio id=\"$playerId\" src=\"${escapeHtml(block.url)}\" preload=\"metadata\"></audio>\n")
                            } else {
                                writer.write("  <p style=\"color:#f87171;\">Arquivo de áudio não encontrado</p>\n")
                            }

                            writer.write("  <div class=\"audio-controls\">\n")
                            writer.write("    <button class=\"play-btn\" onclick=\"toggleCitraAudio('$playerId', this)\">▶</button>\n")
                            writer.write("    <input type=\"range\" class=\"scrubber\" id=\"scrub_$playerId\" value=\"0\" min=\"0\" max=\"100\" step=\"0.1\" oninput=\"seekCitraAudio('$playerId', this.value)\">\n")
                            writer.write("    <span class=\"time-label\" id=\"time_$playerId\">00:00 / --:--</span>\n")
                            writer.write("  </div>\n")
                            writer.write("</div>\n")
                        }
                    }
                }
            }
            writeHtmlBlocks(blocks, 0)

            // JavaScript & Footer
            writer.write("""
<script>
function formatTime(s) {
  if (isNaN(s)) return "00:00";
  var m = Math.floor(s / 60);
  var sec = Math.floor(s % 60);
  return (m < 10 ? "0" + m : m) + ":" + (sec < 10 ? "0" + sec : sec);
}
function toggleCitraAudio(id, btn) {
  var a = document.getElementById(id);
  if (!a) return;
  if (a.paused) {
    a.play();
    btn.innerHTML = "⏸";
  } else {
    a.pause();
    btn.innerHTML = "▶";
  }
}
function seekCitraAudio(id, val) {
  var a = document.getElementById(id);
  if (!a || !a.duration) return;
  a.currentTime = (val / 100) * a.duration;
}
document.addEventListener("DOMContentLoaded", function() {
  var audios = document.querySelectorAll("audio");
  audios.forEach(function(a) {
    var id = a.id;
    var scrub = document.getElementById("scrub_" + id);
    var timeLbl = document.getElementById("time_" + id);
    a.addEventListener("timeupdate", function() {
      if (a.duration && scrub) {
        scrub.value = (a.currentTime / a.duration) * 100;
      }
      if (timeLbl) {
        timeLbl.innerText = formatTime(a.currentTime) + " / " + formatTime(a.duration);
      }
    });
    a.addEventListener("loadedmetadata", function() {
      if (timeLbl) {
        timeLbl.innerText = "00:00 / " + formatTime(a.duration);
      }
    });
    a.addEventListener("ended", function() {
      var btn = a.parentElement ? a.parentElement.querySelector(".play-btn") : null;
      if (btn) btn.innerHTML = "▶";
      if (scrub) scrub.value = 0;
    });
  });
});
</script>
<div class="footer">Gerado por 🍊 Citra • Gestão Inteligente &amp; Hábitos</div>
</div>
</body>
</html>
""".trimIndent())

            writer.flush()
        }
    }

    fun shareUri(context: Context, uri: Uri, mimeType: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    data class BatchExportOutput(
        val uri: Uri,
        val mimeType: String,
        val fileName: String,
        val exportedCount: Int,
        val skippedCount: Int
    )

    /**
     * Memory-safe, streaming batch exporter for multi-selected notes (Markdown, PDF, DOCX).
     * Reports progress per note and streams output directly to disk to handle large datasets cleanly.
     */
    fun exportNotesBatch(
        context: Context,
        notes: List<Note>,
        format: BatchExportFormat,
        themeColor: Int = Color.parseColor("#FF6F00"),
        onProgress: (exported: Int, total: Int, currentTitle: String) -> Unit = { _, _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): BatchExportOutput {
        require(notes.isNotEmpty()) { "Nenhuma nota selecionada para exportar." }

        val exportDir = getExportDir(context)
        val total = notes.size

        if (format == BatchExportFormat.JSON_BACKUP) {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val jsonFile = File(exportDir, "citra_notas_$timestamp.json")
            val array = JSONArray()
            var count = 0
            for (note in notes) {
                if (isCancelled()) throw IllegalStateException("Exportação cancelada pelo usuário.")
                val obj = JSONObject().apply {
                    put("uuid", note.uuid)
                    put("title", note.title)
                    put("content", note.content)
                    put("category", note.category)
                    put("iconEmoji", note.iconEmoji)
                    put("noteColor", note.noteColor ?: "DEFAULT")
                    put("documentType", note.documentType)
                    put("externalUri", note.externalUri ?: "")
                    put("updatedAt", note.updatedAt)
                }
                array.put(obj)
                count++
                onProgress(count, total, note.title.ifBlank { "Sem Título" })
            }
            val root = JSONObject().apply {
                put("app", "Citra")
                put("exportedAt", System.currentTimeMillis())
                put("count", array.length())
                put("notes", array)
            }
            jsonFile.writeText(root.toString(2), Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", jsonFile)
            return BatchExportOutput(
                uri = uri,
                mimeType = format.mimeType,
                fileName = jsonFile.name,
                exportedCount = count,
                skippedCount = 0
            )
        }

        // Single note direct export (when non-ZIP is preferable and supported)
        if (notes.size == 1) {
            val single = notes.first()
            val title = single.title.ifBlank { "Sem Título" }
            val docType = single.resolvedDocumentType
            if (docType == NoteDocumentType.PDF && format == BatchExportFormat.PDF && !single.externalUri.isNullOrBlank()) {
                val dest = File(exportDir, "${sanitizeFilename(title)}.pdf")
                val copied = ExternalDocumentUriHelper.openInputStream(context, single.externalUri)?.use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                    true
                } ?: false
                if (copied) {
                    onProgress(1, 1, title)
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
                    return BatchExportOutput(uri, format.mimeType, dest.name, 1, 0)
                }
            } else if (docType == NoteDocumentType.DOCX && format == BatchExportFormat.DOCX && !single.externalUri.isNullOrBlank()) {
                val dest = File(exportDir, "${sanitizeFilename(title)}.docx")
                val copied = ExternalDocumentUriHelper.openInputStream(context, single.externalUri)?.use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                    true
                } ?: false
                if (copied) {
                    onProgress(1, 1, title)
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
                    return BatchExportOutput(uri, format.mimeType, dest.name, 1, 0)
                }
            } else if (docType == NoteDocumentType.MARKDOWN) {
                val blocks = SmoothMarkdownConverter.markdownToBlocks(single.content)
                val uri = when (format) {
                    BatchExportFormat.DOCX -> exportToDocx(context, title, single.category, blocks, themeColor)
                    BatchExportFormat.PDF -> exportToPdf(context, title, single.category, blocks, themeColor)
                    BatchExportFormat.MARKDOWN -> exportToMdFile(context, title, blocks)
                    BatchExportFormat.HTML -> exportToHtmlFile(context, title, single.category, blocks, themeColor)
                    BatchExportFormat.TXT -> exportToTxtFile(context, title, single.category, blocks)
                    BatchExportFormat.JSON_BACKUP -> exportToMdFile(context, title, blocks)
                }
                onProgress(1, 1, title)
                return BatchExportOutput(
                    uri = uri,
                    mimeType = format.mimeType,
                    fileName = "${sanitizeFilename(title)}.${format.extension}",
                    exportedCount = 1,
                    skippedCount = 0
                )
            }
        }

        // Multi-note or heterogeneous export -> single streamed .zip archive
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val zipFile = File(exportDir, "citra_exportacao_$timestamp.zip")
        val tempWorkDir = File(exportDir, "batch_tmp_$timestamp").apply { mkdirs() }
        val usedNames = mutableSetOf<String>()
        var exported = 0
        var skipped = 0

        fun uniqueEntryName(base: String, ext: String): String {
            var candidate = "${sanitizeFilename(base)}.$ext"
            var suffix = 2
            while (!usedNames.add(candidate.lowercase())) {
                candidate = "${sanitizeFilename(base)}_$suffix.$ext"
                suffix++
            }
            return candidate
        }

        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile), 32768), Charsets.UTF_8).use { zos ->
                for ((idx, note) in notes.withIndex()) {
                    if (isCancelled()) throw IllegalStateException("Exportação cancelada pelo usuário.")
                    val title = note.title.ifBlank { "Nota_${idx + 1}" }
                    onProgress(idx, total, title)

                    val docType = note.resolvedDocumentType
                    try {
                        when (docType) {
                            NoteDocumentType.MARKDOWN -> {
                                val blocks = SmoothMarkdownConverter.markdownToBlocks(note.content)
                                val entryName = uniqueEntryName(title, format.extension)
                                val tmpFile = File(tempWorkDir, "item_${idx}.${format.extension}")
                                when (format) {
                                    BatchExportFormat.DOCX -> writeDocxToFile(
                                        context = context,
                                        destFile = tmpFile,
                                        noteTitle = title,
                                        noteCategory = note.category,
                                        blocks = blocks,
                                        themeColor = themeColor
                                    )
                                    BatchExportFormat.PDF -> {
                                        val pdfUri = exportToPdf(context, title, note.category, blocks, themeColor)
                                        context.contentResolver.openInputStream(pdfUri)?.use { inp ->
                                            FileOutputStream(tmpFile).use { out -> inp.copyTo(out) }
                                        }
                                    }
                                    BatchExportFormat.MARKDOWN -> {
                                        tmpFile.writeText(note.content, Charsets.UTF_8)
                                    }
                                    BatchExportFormat.HTML -> {
                                        streamNoteToHtmlFile(context, tmpFile, title, note.category, blocks, themeColor)
                                    }
                                    BatchExportFormat.TXT -> {
                                        tmpFile.writeText(exportToTxt(title, note.category, blocks), Charsets.UTF_8)
                                    }
                                    BatchExportFormat.JSON_BACKUP -> {
                                        tmpFile.writeText(note.content, Charsets.UTF_8)
                                    }
                                }
                                if (tmpFile.exists() && tmpFile.length() > 0L) {
                                    zos.putNextEntry(ZipEntry(entryName))
                                    FileInputStream(tmpFile).use { it.copyTo(zos, 32768) }
                                    zos.closeEntry()
                                    tmpFile.delete()
                                    exported++
                                } else {
                                    skipped++
                                }
                            }

                            NoteDocumentType.PDF,
                            NoteDocumentType.DOCX,
                            NoteDocumentType.EPUB,
                            NoteDocumentType.MOBI,
                            NoteDocumentType.CBZ,
                            NoteDocumentType.FB2,
                            NoteDocumentType.PPT -> {
                                val ext = docType.fileExtension
                                val stream = note.externalUri?.let {
                                    ExternalDocumentUriHelper.openInputStream(context, it)
                                }
                                if (stream != null) {
                                    stream.use { input ->
                                        val shouldConvertFromDocxToFormat = (docType == NoteDocumentType.DOCX || docType == NoteDocumentType.PPT) &&
                                            format in setOf(BatchExportFormat.MARKDOWN, BatchExportFormat.TXT, BatchExportFormat.HTML)
                                        val shouldConvertFromEbookToFormat = docType.isEbookOrComic &&
                                            format in setOf(BatchExportFormat.MARKDOWN, BatchExportFormat.TXT, BatchExportFormat.HTML)
                                        if (shouldConvertFromDocxToFormat) {
                                            val conv = DocxDocumentEngine.convertToMarkdown(input)
                                            if (conv is DocxConversionResult.Success) {
                                                val blocks = SmoothMarkdownConverter.markdownToBlocks(conv.markdown)
                                                val entryName = uniqueEntryName(title, format.extension)
                                                val tmpFile = File(tempWorkDir, "doc_${idx}.${format.extension}")
                                                when (format) {
                                                    BatchExportFormat.MARKDOWN -> tmpFile.writeText(conv.markdown, Charsets.UTF_8)
                                                    BatchExportFormat.TXT -> tmpFile.writeText(exportToTxt(title, note.category, blocks), Charsets.UTF_8)
                                                    BatchExportFormat.HTML -> streamNoteToHtmlFile(context, tmpFile, title, note.category, blocks, themeColor)
                                                    else -> tmpFile.writeText(conv.markdown, Charsets.UTF_8)
                                                }
                                                zos.putNextEntry(ZipEntry(entryName))
                                                FileInputStream(tmpFile).use { it.copyTo(zos, 32768) }
                                                zos.closeEntry()
                                                tmpFile.delete()
                                                exported++
                                            } else {
                                                skipped++
                                            }
                                        } else if (shouldConvertFromEbookToFormat && !note.externalUri.isNullOrBlank()) {
                                            val md = EbookComicEngine.extractMarkdown(context, note.externalUri, docType)
                                            if (!md.isNullOrBlank()) {
                                                val blocks = SmoothMarkdownConverter.markdownToBlocks(md)
                                                val entryName = uniqueEntryName(title, format.extension)
                                                val tmpFile = File(tempWorkDir, "doc_${idx}.${format.extension}")
                                                when (format) {
                                                    BatchExportFormat.MARKDOWN -> tmpFile.writeText(md, Charsets.UTF_8)
                                                    BatchExportFormat.TXT -> tmpFile.writeText(exportToTxt(title, note.category, blocks), Charsets.UTF_8)
                                                    BatchExportFormat.HTML -> streamNoteToHtmlFile(context, tmpFile, title, note.category, blocks, themeColor)
                                                    else -> tmpFile.writeText(md, Charsets.UTF_8)
                                                }
                                                zos.putNextEntry(ZipEntry(entryName))
                                                FileInputStream(tmpFile).use { it.copyTo(zos, 32768) }
                                                zos.closeEntry()
                                                tmpFile.delete()
                                                exported++
                                            } else {
                                                val entryName = uniqueEntryName(title, ext)
                                                zos.putNextEntry(ZipEntry(entryName))
                                                input.copyTo(zos, 32768)
                                                zos.closeEntry()
                                                exported++
                                            }
                                        } else {
                                            val entryName = uniqueEntryName(title, ext)
                                            zos.putNextEntry(ZipEntry(entryName))
                                            input.copyTo(zos, 32768)
                                            zos.closeEntry()
                                            exported++
                                        }
                                    }
                                } else {
                                    skipped++
                                }
                            }
                        }
                    } catch (e: IllegalStateException) {
                        throw e
                    } catch (_: Throwable) {
                        skipped++
                    }
                    onProgress(idx + 1, total, title)
                }
            }
        } finally {
            tempWorkDir.deleteRecursively()
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
        return BatchExportOutput(
            uri = uri,
            mimeType = "application/zip",
            fileName = zipFile.name,
            exportedCount = exported,
            skippedCount = skipped
        )
    }

    private fun createStaticLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): StaticLayout {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(10))
                .setAlignment(alignment)
                .setLineSpacing(0f, 1.15f)
                .setIncludePad(false)
                .build()
        } else {
            @Suppress("DEPRECATION")
            StaticLayout(text, paint, width.coerceAtLeast(10), alignment, 1.15f, 0f, false)
        }
    }
}
