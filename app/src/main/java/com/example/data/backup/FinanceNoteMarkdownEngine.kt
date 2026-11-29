package com.example.data.backup

import com.example.data.model.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class FinancePeriodWindow(
    val startMillis: Long,
    val endMillis: Long,
    val label: String,
    val periodKey: String
)

object FinanceNoteMarkdownEngine {

    private val monthNamesPt = arrayOf(
        "Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho",
        "Julho", "Agosto", "Setembro", "Outubro", "Novembro", "Dezembro"
    )

    fun computePeriodWindow(
        frequency: FinanceLinkFrequency,
        nowMillis: Long = System.currentTimeMillis()
    ): FinancePeriodWindow {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return when (frequency) {
            FinanceLinkFrequency.DAILY -> {
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val start = cal.timeInMillis
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                val end = cal.timeInMillis
                val fmt = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "AO"))
                val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                FinancePeriodWindow(start, end, fmt.format(Date(start)), keyFmt.format(Date(start)))
            }
            FinanceLinkFrequency.WEEKLY -> {
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                val end = cal.timeInMillis
                cal.add(Calendar.DAY_OF_YEAR, -6)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val start = cal.timeInMillis
                val fmt = SimpleDateFormat("dd/MM", Locale("pt", "AO"))
                val weekNum = cal.get(Calendar.WEEK_OF_YEAR)
                val year = cal.get(Calendar.YEAR)
                FinancePeriodWindow(
                    start,
                    end,
                    "Semana $weekNum (${fmt.format(Date(start))} – ${fmt.format(Date(end))})",
                    "$year-W$weekNum"
                )
            }
            FinanceLinkFrequency.ANNUAL -> {
                val year = cal.get(Calendar.YEAR)
                cal.set(year, Calendar.JANUARY, 1, 0, 0, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val start = cal.timeInMillis
                cal.set(year, Calendar.DECEMBER, 31, 23, 59, 59)
                cal.set(Calendar.MILLISECOND, 999)
                val end = cal.timeInMillis
                FinancePeriodWindow(start, end, "Ano $year", "$year")
            }
            FinanceLinkFrequency.MONTHLY, FinanceLinkFrequency.MANUAL -> {
                val year = cal.get(Calendar.YEAR)
                val month = cal.get(Calendar.MONTH)
                cal.set(year, month, 1, 0, 0, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val start = cal.timeInMillis
                val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                cal.set(year, month, maxDay, 23, 59, 59)
                cal.set(Calendar.MILLISECOND, 999)
                val end = cal.timeInMillis
                val monthName = monthNamesPt[month]
                FinancePeriodWindow(
                    start,
                    end,
                    "$monthName $year",
                    String.format(Locale.US, "%04d-%02d", year, month + 1)
                )
            }
        }
    }

    fun resolveNewNoteTitle(template: String, nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val monthName = monthNamesPt[cal.get(Calendar.MONTH)]
        val year = cal.get(Calendar.YEAR).toString()
        val day = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        return template
            .replace("{mês}", monthName, ignoreCase = true)
            .replace("{mes}", monthName, ignoreCase = true)
            .replace("{ano}", year, ignoreCase = true)
            .replace("{dia}", day, ignoreCase = true)
    }

    fun isDueForExecution(link: FinanceNoteLink, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (link.status != "ACTIVE") return false
        val freq = FinanceLinkFrequency.fromId(link.frequency)
        if (freq == FinanceLinkFrequency.MANUAL) return false
        val last = link.lastExecutedAt ?: return true
        val elapsedMillis = nowMillis - last
        val minIntervalMillis = when (freq) {
            FinanceLinkFrequency.DAILY -> 20L * 60L * 60L * 1000L
            FinanceLinkFrequency.WEEKLY -> 6L * 24L * 60L * 60L * 1000L
            FinanceLinkFrequency.MONTHLY -> 27L * 24L * 60L * 60L * 1000L
            FinanceLinkFrequency.ANNUAL -> 360L * 24L * 60L * 60L * 1000L
            FinanceLinkFrequency.MANUAL -> Long.MAX_VALUE
        }
        return elapsedMillis >= minIntervalMillis
    }

    private val FIN_MARKER_GENERIC_REGEX = Regex("(?i)<!--\\s*citra:fin:[^\\r\\n]*?-->\\s*\\n?")
    private val FIN_MARKER_START_REGEX = Regex("<!--\\s*citra:fin:inicio[^\\r\\n]*?-->\\s*\\n?")
    private val FIN_MARKER_END_REGEX = Regex("<!--\\s*citra:fin:fim[^\\r\\n]*?-->\\s*\\n?")

    fun stripFinanceMarkers(content: String): String {
        if (!content.contains("citra:fin:", ignoreCase = true)) {
            return content
        }
        return content
            .replace(FIN_MARKER_GENERIC_REGEX, "")
            .replace(FIN_MARKER_START_REGEX, "")
            .replace(FIN_MARKER_END_REGEX, "")
            .trim()
    }

    fun hasManagedBlock(content: String, blockId: String): Boolean {
        val startRegex = Regex("(?i)<!--\\s*citra:fin:inicio\\s+id=${Regex.escape(blockId)}[^>]*-->")
        val endRegex = Regex("(?i)<!--\\s*citra:fin:fim\\s+id=${Regex.escape(blockId)}\\s*-->")
        return (startRegex.containsMatchIn(content) && endRegex.containsMatchIn(content)) || content.isNotBlank()
    }

    fun buildStartMarker(link: FinanceNoteLink, periodKey: String? = null): String {
        return ""
    }

    fun buildEndMarker(blockId: String): String {
        return ""
    }

    fun replaceOrInsertManagedBlock(
        originalContent: String,
        link: FinanceNoteLink,
        innerMarkdown: String,
        periodWindow: FinancePeriodWindow
    ): String {
        val mode = FinanceLinkWriteMode.fromId(link.writeMode)
        val trimmedIncoming = innerMarkdown.trim()

        // Marker compatibility path (legacy notes that still had markers)
        val startRegex = Regex("(?i)<!--\\s*citra:fin:inicio\\s+id=${Regex.escape(link.blockId)}[^>]*-->")
        val endRegex = Regex("(?i)<!--\\s*citra:fin:fim\\s+id=${Regex.escape(link.blockId)}\\s*-->")
        val startMatch = startRegex.find(originalContent)
        val endMatch = if (startMatch != null) endRegex.find(originalContent, startMatch.range.last + 1) else null
        if (startMatch != null && endMatch != null) {
            val existingSlice = originalContent.substring(startMatch.range.last + 1, endMatch.range.first)
            val mergedSlice = upsertFinanceSectionsIntoMarkdown(existingSlice, trimmedIncoming)
            val replaced = originalContent.replaceRange(startMatch.range.first..endMatch.range.last, mergedSlice)
            return stripFinanceMarkers(replaced)
        }

        val clean = stripFinanceMarkers(originalContent)
        if (trimmedIncoming.isEmpty()) return clean

        if (mode == FinanceLinkWriteMode.APPEND_SECTION) {
            val periodHeading = "### ${periodWindow.label}"
            val lines = clean.lines()
            val headingIdx = lines.indexOfFirst { it.trim().equals(periodHeading, ignoreCase = true) }
            if (headingIdx >= 0) {
                var sectionEnd = lines.size
                for (i in (headingIdx + 1) until lines.size) {
                    val t = lines[i].trim()
                    if (t.startsWith("## ") || t == "---" ||
                        (t.startsWith("### ") && !isFinanceSubheading(t))
                    ) {
                        sectionEnd = i
                        break
                    }
                }
                val before = lines.subList(0, headingIdx + 1).joinToString("\n")
                val existingPeriodBody = lines.subList(headingIdx + 1, sectionEnd).joinToString("\n")
                val after = if (sectionEnd < lines.size) lines.subList(sectionEnd, lines.size).joinToString("\n") else ""
                val mergedBody = upsertFinanceSectionsIntoMarkdown(existingPeriodBody, trimmedIncoming)
                return buildString {
                    append(before.trimEnd())
                    append("\n")
                    append(mergedBody.trim())
                    if (after.isNotBlank()) {
                        append("\n\n")
                        append(after.trimStart())
                    }
                }.trim()
            }
            val section = "\n\n$periodHeading\n$trimmedIncoming"
            return (clean + section).trim()
        }

        if (clean.isBlank()) return trimmedIncoming
        return upsertFinanceSectionsIntoMarkdown(clean, trimmedIncoming)
    }

    private val KNOWN_SUBHEADINGS = setOf(
        "### rendas",
        "### despesas obrigatórias",
        "### despesas opcionais"
    )

    private fun isFinanceSubheading(trimmedLine: String): Boolean {
        val low = trimmedLine.lowercase()
        return low in KNOWN_SUBHEADINGS
    }

    private data class ParsedFinanceTable(
        val heading: String?, // e.g. "### Despesas Obrigatórias", null for unheaded table
        val noteLine: String?, // e.g. "_Estas despesas não serão calculadas no saldo final._"
        val headers: List<String>,
        val rows: List<List<String>>
    ) {
        val signature: String
            get() = heading?.trim()?.lowercase() ?: "__unheaded__"

        fun toMarkdown(): String {
            val sb = StringBuilder()
            if (!heading.isNullOrBlank()) {
                sb.append(heading).append("\n")
            }
            if (!noteLine.isNullOrBlank()) {
                sb.append(noteLine).append("\n\n")
            }
            sb.append("| ").append(headers.joinToString(" | ")).append(" |\n")
            sb.append("|").append(headers.joinToString("|") { "---" }).append("|\n")
            rows.forEach { r ->
                val padded = if (r.size >= headers.size) r.take(headers.size) else r + List(headers.size - r.size) { "—" }
                sb.append("| ").append(padded.joinToString(" | ")).append(" |\n")
            }
            return sb.toString().trimEnd()
        }
    }

    private data class ParsedFinanceSummaryTable(
        val kind: String, // "TOTAL_EXPENSES", "TOTAL_OPTIONAL", "TOTAL_INCOME"
        val rawMarkdown: String
    )

    private data class ParsedFinancePayload(
        val itemTables: List<ParsedFinanceTable>,
        val summaryTables: List<ParsedFinanceSummaryTable>,
        val autoSummaryBlock: String?,
        val alertLine: String?,
        val emptyPeriodLine: String?
    )

    private fun parseRowCells(line: String): List<String> {
        val parts = line.trim().split("|")
        if (parts.size < 3) return emptyList()
        return parts.subList(1, parts.size - 1).map { it.trim() }
    }

    private fun isDelimiterRow(cells: List<String>): Boolean {
        return cells.isNotEmpty() && cells.all { cell ->
            val t = cell.trim()
            t.isNotEmpty() && t.all { it == '-' || it == ':' }
        }
    }

    private fun classifySummaryKind(headers: List<String>): String? {
        val h0 = headers.firstOrNull()?.trim()?.lowercase() ?: return null
        return when {
            h0.startsWith("total das despesas") -> "TOTAL_EXPENSES"
            h0.startsWith("total dos opcionais") -> "TOTAL_OPTIONAL"
            h0.startsWith("total das rendas") -> "TOTAL_INCOME"
            else -> null
        }
    }

    private fun normalizeItemKey(cell: String): String {
        return cell.replace("**", "").trim().lowercase()
    }

    private fun mergeFinanceTableRows(
        existingHeaders: List<String>,
        existingRows: List<List<String>>,
        incomingHeaders: List<String>,
        incomingRows: List<List<String>>
    ): List<List<String>> {
        val targetCols = incomingHeaders.size.coerceAtLeast(1)

        // Key incoming rows with occurrence index so items with identical names match 1-to-1
        val incomingOccurrences = mutableMapOf<String, Int>()
        val incomingIndexed = incomingRows.map { row ->
            val norm = normalizeItemKey(row.firstOrNull().orEmpty())
            val occ = incomingOccurrences[norm] ?: 0
            incomingOccurrences[norm] = occ + 1
            Triple(norm, occ, row)
        }
        val incomingMap = incomingIndexed.associateBy { it.first to it.second }
        val consumedKeys = mutableSetOf<Pair<String, Int>>()

        val existingOccurrences = mutableMapOf<String, Int>()
        val result = mutableListOf<List<String>>()

        for (oldRow in existingRows) {
            val norm = normalizeItemKey(oldRow.firstOrNull().orEmpty())
            val occ = existingOccurrences[norm] ?: 0
            existingOccurrences[norm] = occ + 1
            val key = norm to occ
            val fresh = incomingMap[key]
            if (fresh != null) {
                consumedKeys.add(key)
                result.add(fresh.third)
            } else {
                // Keep non-matching/custom row resized cleanly to target columns
                val adapted = if (oldRow.size >= targetCols) oldRow.take(targetCols) else oldRow + List(targetCols - oldRow.size) { "—" }
                result.add(adapted)
            }
        }

        for ((norm, occ, row) in incomingIndexed) {
            if ((norm to occ) !in consumedKeys) {
                result.add(row)
            }
        }
        return result
    }

    private fun parseIncomingFinancePayload(markdown: String): ParsedFinancePayload {
        val lines = markdown.lines()
        val itemTables = mutableListOf<ParsedFinanceTable>()
        val summaryTables = mutableListOf<ParsedFinanceSummaryTable>()
        var autoSummaryBlock: String? = null
        var alertLine: String? = null
        var emptyPeriodLine: String? = null

        var i = 0
        var pendingHeading: String? = null
        var pendingNote: String? = null

        while (i < lines.size) {
            val raw = lines[i]
            val t = raw.trim()
            when {
                t.startsWith("_Sem lançamentos neste período") -> {
                    emptyPeriodLine = t
                    i++
                }
                t.startsWith("### ") -> {
                    pendingHeading = t
                    pendingNote = null
                    i++
                }
                t.startsWith("_Estas despesas não serão calculadas") -> {
                    pendingNote = t
                    i++
                }
                t.startsWith("|") && t.endsWith("|") && t.count { it == '|' } >= 2 -> {
                    val tableLines = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith("|") && lines[i].trim().endsWith("|")) {
                        tableLines.add(lines[i].trim())
                        i++
                    }
                    val parsedRows = tableLines.map { parseRowCells(it) }.filter { it.isNotEmpty() && !isDelimiterRow(it) }
                    if (parsedRows.isNotEmpty()) {
                        val headers = parsedRows.first()
                        val dataRows = parsedRows.drop(1)
                        val summaryKind = classifySummaryKind(headers)
                        if (summaryKind != null) {
                            summaryTables.add(ParsedFinanceSummaryTable(summaryKind, tableLines.joinToString("\n")))
                        } else {
                            itemTables.add(
                                ParsedFinanceTable(
                                    heading = pendingHeading,
                                    noteLine = pendingNote,
                                    headers = headers,
                                    rows = dataRows
                                )
                            )
                            pendingHeading = null
                            pendingNote = null
                        }
                    }
                }
                t.startsWith("**Resumo automático") -> {
                    val sb = StringBuilder(t)
                    i++
                    while (i < lines.size && lines[i].trim().startsWith("- ")) {
                        sb.append("\n").append(lines[i].trimEnd())
                        i++
                    }
                    autoSummaryBlock = sb.toString()
                }
                t.startsWith("> ⚠️ **Alerta de inconsistência:**") || t.contains("Alerta de inconsistência") && t.startsWith(">") -> {
                    alertLine = t
                    i++
                }
                else -> i++
            }
        }
        return ParsedFinancePayload(
            itemTables = itemTables,
            summaryTables = summaryTables,
            autoSummaryBlock = autoSummaryBlock,
            alertLine = alertLine,
            emptyPeriodLine = emptyPeriodLine
        )
    }

    private fun upsertFinanceSectionsIntoMarkdown(existing: String, incoming: String): String {
        val payload = parseIncomingFinancePayload(incoming)

        if (payload.emptyPeriodLine != null && payload.itemTables.isEmpty()) {
            val lines = existing.lines().toMutableList()
            val idx = lines.indexOfFirst { it.trim().startsWith("_Sem lançamentos neste período") }
            return if (idx >= 0) {
                lines[idx] = payload.emptyPeriodLine
                lines.joinToString("\n").trim()
            } else {
                val trimmed = existing.trim()
                if (trimmed.isEmpty()) payload.emptyPeriodLine else "$trimmed\n\n${payload.emptyPeriodLine}"
            }
        }

        val incomingBySig = payload.itemTables.associateBy { it.signature }
        val consumedItemSigs = mutableSetOf<String>()
        val incomingSummaryByKind = payload.summaryTables.associateBy { it.kind }
        val consumedSummaries = mutableSetOf<String>()
        var consumedAutoSummary = false
        var consumedAlert = false

        val outChunks = mutableListOf<String>()
        val lines = existing.lines()
        var i = 0
        var lastFinanceChunkIndex = -1

        while (i < lines.size) {
            val t = lines[i].trim()

            // Remove stale "_Sem lançamentos..." line once real finance rows arrive
            if (t.startsWith("_Sem lançamentos neste período")) {
                i++
                continue
            }

            // Check if a "### <Heading>" precedes a markdown table that matches an incoming item table
            if (t.startsWith("### ")) {
                val sig = t.lowercase()
                val matchingIncoming = incomingBySig[sig]
                if (matchingIncoming != null) {
                    var scan = i + 1
                    var foundNote: String? = null
                    while (scan < lines.size && lines[scan].trim().isBlank()) scan++
                    if (scan < lines.size && lines[scan].trim().startsWith("_Estas despesas")) {
                        foundNote = lines[scan].trim()
                        scan++
                        while (scan < lines.size && lines[scan].trim().isBlank()) scan++
                    }
                    if (scan < lines.size && lines[scan].trim().startsWith("|") && lines[scan].trim().endsWith("|")) {
                        val existingTableLines = mutableListOf<String>()
                        while (scan < lines.size && lines[scan].trim().startsWith("|") && lines[scan].trim().endsWith("|")) {
                            existingTableLines.add(lines[scan].trim())
                            scan++
                        }
                        if (sig in consumedItemSigs) {
                            // Deduplicate any pre-existing repeated table for the same section
                            i = scan
                            continue
                        }
                        val parsedExisting = existingTableLines.map { parseRowCells(it) }.filter { it.isNotEmpty() && !isDelimiterRow(it) }
                        val existingHeaders = parsedExisting.firstOrNull() ?: matchingIncoming.headers
                        val existingDataRows = if (parsedExisting.size > 1) parsedExisting.drop(1) else emptyList()
                        val mergedRows = mergeFinanceTableRows(
                            existingHeaders = existingHeaders,
                            existingRows = existingDataRows,
                            incomingHeaders = matchingIncoming.headers,
                            incomingRows = matchingIncoming.rows
                        )
                        val updatedTable = matchingIncoming.copy(
                            noteLine = matchingIncoming.noteLine ?: foundNote,
                            rows = mergedRows
                        )
                        outChunks.add(updatedTable.toMarkdown())
                        lastFinanceChunkIndex = outChunks.lastIndex
                        consumedItemSigs.add(sig)
                        i = scan
                        continue
                    }
                }
            }

            // Standalone markdown table (either Summary table OR unheaded Item table)
            if (t.startsWith("|") && t.endsWith("|") && t.count { it == '|' } >= 2) {
                val existingTableLines = mutableListOf<String>()
                var scan = i
                while (scan < lines.size && lines[scan].trim().startsWith("|") && lines[scan].trim().endsWith("|")) {
                    existingTableLines.add(lines[scan].trim())
                    scan++
                }
                val parsedExisting = existingTableLines.map { parseRowCells(it) }.filter { it.isNotEmpty() && !isDelimiterRow(it) }
                val existingHeaders = parsedExisting.firstOrNull().orEmpty()
                val existingDataRows = if (parsedExisting.size > 1) parsedExisting.drop(1) else emptyList()

                val summaryKind = classifySummaryKind(existingHeaders)
                if (summaryKind != null && incomingSummaryByKind.containsKey(summaryKind)) {
                    if (summaryKind !in consumedSummaries) {
                        outChunks.add(incomingSummaryByKind.getValue(summaryKind).rawMarkdown)
                        lastFinanceChunkIndex = outChunks.lastIndex
                        consumedSummaries.add(summaryKind)
                    }
                    i = scan
                    continue
                }

                val isGenericFinanceTable = existingHeaders.firstOrNull()?.trim()?.equals("Item", ignoreCase = true) == true
                val unheadedIncoming = incomingBySig["__unheaded__"]
                if (isGenericFinanceTable && unheadedIncoming != null) {
                    if ("__unheaded__" !in consumedItemSigs) {
                        val mergedRows = mergeFinanceTableRows(
                            existingHeaders = existingHeaders,
                            existingRows = existingDataRows,
                            incomingHeaders = unheadedIncoming.headers,
                            incomingRows = unheadedIncoming.rows
                        )
                        outChunks.add(unheadedIncoming.copy(rows = mergedRows).toMarkdown())
                        lastFinanceChunkIndex = outChunks.lastIndex
                        consumedItemSigs.add("__unheaded__")
                    }
                    i = scan
                    continue
                }

                outChunks.add(existingTableLines.joinToString("\n"))
                i = scan
                continue
            }

            // Existing Auto Summary block
            if (t.startsWith("**Resumo automático")) {
                var scan = i + 1
                while (scan < lines.size && lines[scan].trim().startsWith("- ")) {
                    scan++
                }
                if (payload.autoSummaryBlock != null) {
                    if (!consumedAutoSummary) {
                        outChunks.add(payload.autoSummaryBlock)
                        lastFinanceChunkIndex = outChunks.lastIndex
                        consumedAutoSummary = true
                    }
                    i = scan
                    continue
                }
            }

            // Existing Inconsistency Alert line
            if (t.startsWith("> ⚠️ **Alerta de inconsistência:**") || (t.contains("Alerta de inconsistência") && t.startsWith(">"))) {
                if (payload.alertLine != null) {
                    if (!consumedAlert) {
                        outChunks.add(payload.alertLine)
                        lastFinanceChunkIndex = outChunks.lastIndex
                        consumedAlert = true
                    }
                }
                i++
                continue
            }

            outChunks.add(lines[i])
            i++
        }

        // Gather any new sections/tables/summaries not previously present in the note
        val newAdditions = mutableListOf<String>()
        payload.itemTables.forEach { tbl ->
            if (tbl.signature !in consumedItemSigs) {
                newAdditions.add(tbl.toMarkdown())
            }
        }
        payload.summaryTables.forEach { st ->
            if (st.kind !in consumedSummaries) {
                newAdditions.add(st.rawMarkdown)
            }
        }
        if (payload.autoSummaryBlock != null && !consumedAutoSummary) {
            newAdditions.add(payload.autoSummaryBlock)
        }
        if (payload.alertLine != null && !consumedAlert) {
            newAdditions.add(payload.alertLine)
        }

        if (newAdditions.isNotEmpty()) {
            val additionBlock = newAdditions.joinToString("\n\n")
            if (lastFinanceChunkIndex in outChunks.indices) {
                outChunks.add(lastFinanceChunkIndex + 1, "\n$additionBlock\n")
            } else {
                outChunks.add("\n$additionBlock")
            }
        }

        // Collapse excessive blank lines (max 2 consecutive newlines)
        return outChunks.joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    fun filterEntriesForLink(
        allEntries: List<FinanceEntry>,
        link: FinanceNoteLink,
        periodWindow: FinancePeriodWindow
    ): List<FinanceEntry> {
        val catFilter = link.filterCategoriesCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val tagFilter = link.filterTagsCsv
            .split(",")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        return allEntries.filter { entry ->
            if (entry.deletedAt != null) return@filter false
            if (entry.dateMillis !in periodWindow.startMillis..periodWindow.endMillis) return@filter false

            when (FinanceLinkSource.fromId(link.sourceType)) {
                FinanceLinkSource.EXPENSE -> if (entry.type != FinanceEntryType.EXPENSE.id) return@filter false
                FinanceLinkSource.INCOME -> if (entry.type != FinanceEntryType.INCOME.id) return@filter false
                FinanceLinkSource.BOTH -> {}
            }

            if (catFilter.isNotEmpty() && !catFilter.contains(entry.categoryId)) return@filter false
            if (link.filterPriority.isNotBlank() && entry.priority != link.filterPriority) return@filter false
            if (link.filterWallet.isNotBlank() && !entry.walletName.equals(link.filterWallet, ignoreCase = true)) return@filter false
            if (link.filterCurrency.isNotBlank() && !entry.currencyCode.equals(link.filterCurrency, ignoreCase = true)) return@filter false
            if (tagFilter.isNotEmpty()) {
                val entryTags = entry.tagsCsv.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                if (entryTags.intersect(tagFilter).isEmpty()) return@filter false
            }
            true
        }
    }

    fun generateBlockInnerMarkdown(
        link: FinanceNoteLink,
        allEntries: List<FinanceEntry>,
        categories: List<FinanceCategory>,
        currentBalanceMinor: Long,
        defaultCurrency: FinanceCurrency,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<String, Int> {
        val freq = FinanceLinkFrequency.fromId(link.frequency)
        val window = computePeriodWindow(freq, nowMillis)
        val filtered = filterEntriesForLink(allEntries, link, window)
        val categoryMap = categories.associateBy { it.id }

        if (filtered.isEmpty()) {
            val emptyText = if (link.emptyPeriodBehavior == "DO_NOTHING") {
                ""
            } else {
                "_Sem lançamentos neste período (${window.label})._"
            }
            return emptyText to 0
        }

        val extraCols = link.extraColumnsCsv
            .split(",")
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() }

        val sb = StringBuilder()
        var hasInconsistency = false

        fun isPending(e: FinanceEntry): Boolean =
            e.unitPriceMinor == null && e.totalAmountMinor == 0L

        fun formatQty(e: FinanceEntry): String {
            if (isPending(e) && e.quantity == 1.0 && e.unit.isBlank()) return "—"
            val qtyStr = if (e.quantity == e.quantity.toLong().toDouble()) {
                e.quantity.toLong().toString()
            } else {
                String.format(Locale("pt", "AO"), "%.2f", e.quantity).trimEnd('0').trimEnd(',')
            }
            return if (e.unit.isNotBlank()) "$qtyStr ${e.unit}" else qtyStr
        }

        fun appendTable(rows: List<FinanceEntry>) {
            val processed = if (link.mergeSameItems) {
                rows.groupBy { "${it.name.trim().lowercase()}|${it.unit.trim().lowercase()}|${it.unitPriceMinor ?: -1L}" }
                    .values
                    .map { group ->
                        val first = group.first()
                        if (group.size == 1) first
                        else first.copy(
                            quantity = group.sumOf { it.quantity },
                            totalAmountMinor = group.sumOf { it.totalAmountMinor }
                        )
                    }
            } else {
                rows
            }

            val headers = mutableListOf("Item", "Quantidade", "Valor Unit.", "Valor Total")
            if ("CATEGORY" in extraCols) headers.add("Categoria")
            if ("DATE" in extraCols) headers.add("Data")
            if ("COMMENT" in extraCols) headers.add("Comentário")

            sb.append("| ${headers.joinToString(" | ")} |\n")
            sb.append("|${headers.joinToString("|") { "---" }}|\n")

            val dateFmt = SimpleDateFormat("dd/MM", Locale("pt", "AO"))

            processed.forEach { e ->
                val curr = FinanceCurrency.fromCode(e.currencyCode)
                val pending = isPending(e)
                if (!pending && e.unitPriceMinor != null && e.totalAmountMinor > 0L) {
                    val expected = kotlin.math.round(e.quantity * e.unitPriceMinor).toLong()
                    if (expected != e.totalAmountMinor) {
                        hasInconsistency = true
                    }
                }
                val itemName = if (e.priority == FinancePriority.MANDATORY.id && e.type == FinanceEntryType.EXPENSE.id) {
                    "**${e.name}**"
                } else {
                    e.name
                }
                val qtyCol = formatQty(e)
                val unitCol = if (e.unitPriceMinor != null) formatFinanceAmount(e.unitPriceMinor, curr) else "—"
                val totalCol = if (pending) "⚠️ Pendente" else formatFinanceAmount(e.totalAmountMinor, curr)

                val cols = mutableListOf(itemName, qtyCol, unitCol, totalCol)
                if ("CATEGORY" in extraCols) cols.add(categoryMap[e.categoryId]?.name ?: "Outros")
                if ("DATE" in extraCols) cols.add(dateFmt.format(Date(e.dateMillis)))
                if ("COMMENT" in extraCols) cols.add(e.comment.ifBlank { "—" })

                sb.append("| ${cols.joinToString(" | ")} |\n")
            }
        }

        val groupBy = FinanceLinkGroupBy.fromId(link.groupBy)
        val expenses = filtered.filter { it.type == FinanceEntryType.EXPENSE.id }
        val incomes = filtered.filter { it.type == FinanceEntryType.INCOME.id }

        when (groupBy) {
            FinanceLinkGroupBy.PRIORITY -> {
                if (incomes.isNotEmpty()) {
                    sb.append("### Rendas\n")
                    appendTable(incomes)
                    sb.append("\n")
                }
                val mandatoryExp = expenses.filter { it.priority == FinancePriority.MANDATORY.id }
                val optionalExp = expenses.filter { it.priority == FinancePriority.OPTIONAL.id }
                if (mandatoryExp.isNotEmpty()) {
                    sb.append("### Despesas Obrigatórias\n")
                    appendTable(mandatoryExp)
                    sb.append("\n")
                }
                if (optionalExp.isNotEmpty()) {
                    sb.append("### Despesas Opcionais\n")
                    sb.append("_Estas despesas não serão calculadas no saldo final._\n\n")
                    appendTable(optionalExp)
                    sb.append("\n")
                }
            }
            FinanceLinkGroupBy.CATEGORY -> {
                val grouped = filtered.groupBy { categoryMap[it.categoryId]?.name ?: "Outros" }
                grouped.forEach { (catName, list) ->
                    sb.append("### $catName\n")
                    appendTable(list)
                    sb.append("\n")
                }
            }
            FinanceLinkGroupBy.NONE -> {
                appendTable(filtered)
                sb.append("\n")
            }
        }

        // Balance Summary & Simulation
        if (link.includeBalanceSummary) {
            val mandatoryTotal = expenses
                .filter { it.priority == FinancePriority.MANDATORY.id && !isPending(it) }
                .sumOf { it.totalAmountMinor }
            val optionalTotal = expenses
                .filter { it.priority == FinancePriority.OPTIONAL.id && !isPending(it) }
                .sumOf { it.totalAmountMinor }
            val incomeTotal = incomes
                .filter { !isPending(it) }
                .sumOf { it.totalAmountMinor }

            if (expenses.isNotEmpty()) {
                val finalBalance = currentBalanceMinor - mandatoryTotal
                sb.append("| Total das despesas | Saldo | Saldo final |\n")
                sb.append("|---|---|---|\n")
                sb.append(
                    "| ${formatFinanceAmount(mandatoryTotal, defaultCurrency)} | " +
                        "${formatFinanceAmount(currentBalanceMinor, defaultCurrency)} | " +
                        "${formatFinanceAmount(currentBalanceMinor, defaultCurrency)} − ${formatFinanceAmount(mandatoryTotal, defaultCurrency)} = **${formatFinanceAmount(finalBalance, defaultCurrency)}** |\n\n"
                )

                if (optionalTotal > 0L) {
                    val totalWithOptional = mandatoryTotal + optionalTotal
                    val simulatedBalance = currentBalanceMinor - totalWithOptional
                    sb.append("| Total dos opcionais | Saldo final se incluir os opcionais |\n")
                    sb.append("|---|---|\n")
                    sb.append(
                        "| ${formatFinanceAmount(optionalTotal, defaultCurrency)} | " +
                            "${formatFinanceAmount(currentBalanceMinor, defaultCurrency)} − ${formatFinanceAmount(totalWithOptional, defaultCurrency)} = **${formatFinanceAmount(simulatedBalance, defaultCurrency)}** |\n\n"
                    )
                }
            }

            if (incomes.isNotEmpty()) {
                sb.append("| Total das rendas |\n")
                sb.append("|---|\n")
                sb.append("| **${formatFinanceAmount(incomeTotal, defaultCurrency)}** |\n\n")
            }
        }

        // Auto Summary
        if (link.includeAutoSummary && filtered.isNotEmpty()) {
            val validExpenses = expenses.filter { !isPending(it) }
            val topExpense = validExpenses.maxByOrNull { it.totalAmountMinor }
            val totalExp = validExpenses.sumOf { it.totalAmountMinor }
            sb.append("**Resumo automático (${window.label}):**\n")
            if (topExpense != null) {
                sb.append("- Maior despesa: **${topExpense.name}** (${formatFinanceAmount(topExpense.totalAmountMinor, defaultCurrency)})\n")
            }
            if (totalExp > 0L) {
                val byCat = validExpenses.groupBy { categoryMap[it.categoryId]?.name ?: "Outros" }
                    .mapValues { (_, list) -> list.sumOf { it.totalAmountMinor } }
                    .entries
                    .sortedByDescending { it.value }
                    .take(3)
                byCat.forEach { (cat, sum) ->
                    val pct = ((sum.toDouble() / totalExp.toDouble()) * 100.0).toInt()
                    sb.append("- $cat: ${formatFinanceAmount(sum, defaultCurrency)} ($pct%)\n")
                }
            }
            sb.append("\n")
        }



        if (hasInconsistency) {
            sb.append("> ⚠️ **Alerta de inconsistência:** alguns itens possuem quantidade × valor unitário diferente do valor total.\n")
        }

        return sb.toString().trim() to filtered.size
    }

    fun buildNewNoteScaffold(
        template: FinanceNoteTemplate,
        noteTitle: String,
        link: FinanceNoteLink,
        innerMarkdown: String
    ): String {
        val headerNote = when (template) {
            FinanceNoteTemplate.SHOPPING_LIST -> "\n\n## Notas de Compras\n- [ ] Rever preços antes de fechar a lista\n"
            FinanceNoteTemplate.MONTHLY_EXPENSES -> "\n\n## Resumo\nEscreva aqui as suas observações pessoais sobre o mês...\n"
            else -> ""
        }
        return "# $noteTitle\n\n$innerMarkdown$headerNote"
    }
}
