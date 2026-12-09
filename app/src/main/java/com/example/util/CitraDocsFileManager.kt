package com.example.util

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

/**
 * Manages transparent synchronization of Citra notes with physical .md files
 * located in the user-accessible folder: Documents/Citra Docs/
 *
 * This allows notes to be opened, edited, or synced directly with Obsidian,
 * computer file managers, and other external Markdown editors.
 */
object CitraDocsFileManager {

    private const val TAG = "CitraDocsFileManager"
    private const val FOLDER_NAME = "Citra Docs"

    /**
     * Obtains the primary Documents/Citra Docs directory with reliable fallbacks.
     */
    fun getDocsFolder(context: Context): File {
        // 1. Try public Documents directory
        try {
            val publicDocs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            val citraDir = File(publicDocs, FOLDER_NAME)
            if (citraDir.exists() || citraDir.mkdirs()) {
                return citraDir
            }
        } catch (e: Exception) {
            Log.w(TAG, "Public Documents directory inaccessible, trying external app docs", e)
        }

        // 2. Fallback to external files Documents folder
        try {
            val extDocs = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
            if (extDocs != null) {
                val citraDir = File(extDocs, FOLDER_NAME)
                if (citraDir.exists() || citraDir.mkdirs()) {
                    return citraDir
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "External app documents directory failed, falling back to internal storage", e)
        }

        // 3. Fallback to app private filesDir
        val internalDir = File(context.filesDir, FOLDER_NAME)
        if (!internalDir.exists()) {
            internalDir.mkdirs()
        }
        return internalDir
    }

    /**
     * Sanitizes title into a safe filename.
     */
    fun sanitizeFilename(title: String): String {
        val sanitized = title.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .take(80)
        return if (sanitized.isBlank()) "Nota_Sem_Titulo" else sanitized
    }

    /**
     * Embeds a clean, standard identifier comment in markdown content.
     */
    fun buildContentWithFrontmatter(uuid: String, content: String): String {
        val clean = stripFrontmatter(content)
        return "<!-- citra_id: $uuid -->\n$clean"
    }

    private val COMMENT_ID_REGEX = Regex("<!--\\s*citra_id:\\s*([a-zA-Z0-9_-]+)\\s*-->")
    private val COMMENT_STRIP_REGEX = Regex("<!--\\s*citra_id:\\s*[a-zA-Z0-9_-]+\\s*-->\\s*\\n?")
    private val YAML_ID_REGEX = Regex("(?s)^---\\s*\\r?\\n[^\\u0000]{0,800}?citra_id:\\s*([a-zA-Z0-9_-]+)[^\\u0000]{0,400}?\\r?\\n---\\s*\\r?\\n?")
    private val YAML_STRIP_REGEX = Regex("(?s)^---\\s*\\r?\\n[^\\u0000]{0,800}?citra_id:\\s*[a-zA-Z0-9_-]+[^\\u0000]{0,400}?\\r?\\n---\\s*\\r?\\n?")

    /**
     * Extracts UUID from markdown comments or YAML frontmatter.
     */
    fun extractUuidFromMarkdown(content: String): String? {
        val head = if (content.length > 1024) content.substring(0, 1024) else content
        val match = COMMENT_ID_REGEX.find(head) ?: COMMENT_ID_REGEX.find(content)
        if (match != null) return match.groupValues[1].trim()

        if (head.startsWith("---")) {
            val yamlMatch = YAML_ID_REGEX.find(head)
            if (yamlMatch != null) return yamlMatch.groupValues[1].trim()
        }

        return null
    }

    /**
     * Strips frontmatter/citra_id tags so text remains clean for UI editors.
     */
    fun stripFrontmatter(content: String): String {
        if (content.isEmpty()) return content
        var result = if (content.contains("citra_id:")) {
            content.replace(COMMENT_STRIP_REGEX, "")
        } else {
            content
        }
        if (result.startsWith("---")) {
            val headLen = minOf(result.length, 1024)
            val head = result.substring(0, headLen)
            val yamlMatch = YAML_STRIP_REGEX.find(head)
            if (yamlMatch != null) {
                result = result.removeRange(yamlMatch.range.first, yamlMatch.range.last + 1)
            }
        }
        return result.trimStart()
    }

    /**
     * Writes or updates a .md file directly in Documents/Citra Docs/.
     * If oldTitle is provided and different, safely removes the old file to prevent duplicates.
     */
    fun saveNoteMarkdown(
        context: Context,
        title: String,
        content: String,
        uuid: String? = null,
        oldTitle: String? = null
    ): File? {
        return try {
            val folder = getDocsFolder(context)

            // If title was renamed, remove old file so it won't be re-imported as a duplicate
            if (oldTitle != null && oldTitle.isNotBlank() && !oldTitle.equals(title, ignoreCase = true)) {
                deleteNoteMarkdown(context, oldTitle)
            }

            val filename = "${sanitizeFilename(title)}.md"
            val file = File(folder, filename)

            val textToWrite = if (uuid != null && uuid.isNotBlank()) {
                buildContentWithFrontmatter(uuid, content)
            } else {
                content
            }

            val tempFile = File(folder, ".${sanitizeFilename(title)}_${System.currentTimeMillis()}.tmp")
            FileOutputStream(tempFile).use { fos ->
                fos.write(textToWrite.toByteArray(StandardCharsets.UTF_8))
                fos.flush()
            }
            if (!tempFile.renameTo(file)) {
                tempFile.copyTo(file, overwrite = true)
                tempFile.delete()
            }

            // Notify Android media scanner so the file is visible over USB MTP and file managers
            try {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(file.absolutePath),
                    arrayOf("text/markdown", "text/plain"),
                    null
                )
            } catch (_: Exception) {}

            file
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save note markdown file for: $title", e)
            null
        }
    }

    /**
     * Reads a .md file content as a UTF-8 string.
     */
    fun readNoteMarkdown(file: File): String? {
        return try {
            file.readText(StandardCharsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read markdown file: ${file.name}", e)
            null
        }
    }

    /**
     * Returns all existing Citra Docs directories across public, external, and internal app storage.
     */
    fun getAllDocsFolders(context: Context): List<File> {
        val list = mutableListOf<File>()
        try {
            val pub = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), FOLDER_NAME)
            list.add(pub)
        } catch (_: Exception) {}
        try {
            context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)?.let { ext ->
                list.add(File(ext, FOLDER_NAME))
            }
        } catch (_: Exception) {}
        try {
            list.add(File(context.filesDir, FOLDER_NAME))
        } catch (_: Exception) {}
        return list.distinctBy { it.absolutePath }
    }

    /**
     * Deletes a .md file from Documents/Citra Docs/ across all storage targets and MediaStore.
     */
    fun deleteNoteMarkdown(context: Context, title: String, uuid: String? = null): Boolean {
        var deletedAny = false

        fun normalizeStr(s: String): String =
            java.text.Normalizer.normalize(s.lowercase().trim(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")

        val normTitle = normalizeStr(title)
        val sanitizedTitle = normalizeStr(sanitizeFilename(title))

        val targetFilenames = mutableSetOf(
            "${sanitizeFilename(title)}.md".lowercase(),
            "$title.md".lowercase(),
            "${title.trim()}.md".lowercase(),
            "$normTitle.md",
            "$sanitizedTitle.md"
        )
        if (title.isBlank() || title.equals("Sem título", ignoreCase = true) || title.equals("Nota sem título", ignoreCase = true)) {
            targetFilenames.add("nota_sem_titulo.md")
            targetFilenames.add("sem_titulo.md")
        }

        // Helper to check if file matches title or contains UUID
        fun isTargetFile(f: File, filename: String): Boolean {
            val lowerName = filename.lowercase()
            val normName = normalizeStr(filename)
            if (targetFilenames.contains(lowerName) || targetFilenames.contains(normName)) {
                return true
            }
            if (uuid != null && uuid.isNotBlank()) {
                if (lowerName.contains(uuid.lowercase())) return true
                try {
                    if (f.exists() && f.canRead() && f.length() < 256 * 1024) {
                        val header = f.bufferedReader().use { reader ->
                            val sb = StringBuilder()
                            var line = reader.readLine()
                            var linesRead = 0
                            while (line != null && linesRead < 40) {
                                sb.append(line).append("\n")
                                line = reader.readLine()
                                linesRead++
                            }
                            sb.toString()
                        }
                        if (header.contains(uuid, ignoreCase = true)) {
                            return true
                        }
                    }
                } catch (_: Exception) {}
            }
            return false
        }

        // 1. Direct File Deletion across all candidate directories
        val folders = getAllDocsFolders(context)
        for (folder in folders) {
            if (!folder.exists()) continue
            val allFiles = folder.listFiles { f -> f.isFile && f.name.endsWith(".md", ignoreCase = true) } ?: continue
            for (f in allFiles) {
                if (isTargetFile(f, f.name)) {
                    val filePath = f.absolutePath
                    val ok = f.delete()
                    if (ok || !f.exists()) {
                        deletedAny = true
                        try {
                            MediaScannerConnection.scanFile(
                                context,
                                arrayOf(filePath),
                                null,
                                null
                            )
                        } catch (_: Exception) {}
                    }
                }
            }
        }

        // 2. Android MediaStore ContentResolver Deletion (Scoped Storage standard deletion)
        try {
            val externalUri = android.provider.MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                android.provider.MediaStore.MediaColumns._ID,
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                android.provider.MediaStore.MediaColumns.DATA
            )
            // Query files in Documents/Citra Docs or matching display name
            context.contentResolver.query(externalUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)

                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getLong(idCol) else -1L
                    val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val data = if (dataCol >= 0) cursor.getString(dataCol) else null

                    if (name == null || !name.endsWith(".md", ignoreCase = true)) continue
                    val isInCitraDocs = (data != null && data.contains("Citra Docs", ignoreCase = true))

                    if (isInCitraDocs || targetFilenames.contains(name.lowercase()) || (uuid != null && name.contains(uuid, ignoreCase = true))) {
                        val file = if (data != null) File(data) else null
                        val matches = if (file != null) isTargetFile(file, name) else targetFilenames.contains(name.lowercase())
                        if (matches && id != -1L) {
                            try {
                                val deleteUri = android.content.ContentUris.withAppendedId(externalUri, id)
                                context.contentResolver.delete(deleteUri, null, null)
                                deletedAny = true
                                file?.delete()
                            } catch (_: Exception) {}
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore deletion error (non-fatal)", e)
        }

        return deletedAny
    }

    /**
     * Deletes a batch of markdown notes from Documents/Citra Docs/ across all storage targets
     * and MediaStore with a single directory & MediaStore scan pass (O(N) instead of O(N^2)).
     */
    fun deleteNotesMarkdownBatch(context: Context, titleAndUuids: List<Pair<String, String?>>): Int {
        if (titleAndUuids.isEmpty()) return 0

        fun normalizeStr(s: String): String =
            java.text.Normalizer.normalize(s.lowercase().trim(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")

        val targetFilenames = HashSet<String>(titleAndUuids.size * 5)
        val targetUuidsLower = HashSet<String>(titleAndUuids.size)

        for ((title, uuid) in titleAndUuids) {
            val cleanUuid = uuid?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            if (cleanUuid != null) targetUuidsLower.add(cleanUuid)

            val normTitle = normalizeStr(title)
            val sanitized = sanitizeFilename(title)
            val normSanitized = normalizeStr(sanitized)

            targetFilenames.add("${sanitized}.md".lowercase())
            targetFilenames.add("$title.md".lowercase())
            targetFilenames.add("${title.trim()}.md".lowercase())
            targetFilenames.add("$normTitle.md")
            targetFilenames.add("$normSanitized.md")

            if (title.isBlank() || title.equals("Sem título", ignoreCase = true) || title.equals("Nota sem título", ignoreCase = true)) {
                targetFilenames.add("nota_sem_titulo.md")
                targetFilenames.add("sem_titulo.md")
            }
        }

        fun matchesBatch(file: File?, filename: String): Boolean {
            val lowerName = filename.lowercase()
            val normName = normalizeStr(filename)
            if (targetFilenames.contains(lowerName) || targetFilenames.contains(normName)) {
                return true
            }
            if (targetUuidsLower.isNotEmpty()) {
                if (targetUuidsLower.any { lowerName.contains(it) }) return true
                if (file != null) {
                    try {
                        if (file.exists() && file.canRead() && file.length() < 256 * 1024) {
                            val header = file.bufferedReader().use { reader ->
                                val sb = StringBuilder()
                                var line = reader.readLine()
                                var linesRead = 0
                                while (line != null && linesRead < 40) {
                                    sb.append(line).append("\n")
                                    line = reader.readLine()
                                    linesRead++
                                }
                                sb.toString()
                            }.lowercase()
                            if (targetUuidsLower.any { header.contains(it) }) {
                                return true
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
            return false
        }

        var deletedCount = 0
        val deletedPaths = mutableListOf<String>()

        // 1. Direct File Deletion across candidate directories (single pass)
        for (folder in getAllDocsFolders(context)) {
            if (!folder.exists() || !folder.isDirectory) continue
            val allFiles = folder.listFiles { f -> f.isFile && f.name.endsWith(".md", ignoreCase = true) } ?: continue
            for (f in allFiles) {
                if (matchesBatch(f, f.name)) {
                    val filePath = f.absolutePath
                    if (try { f.delete() || !f.exists() } catch (_: Exception) { false }) {
                        deletedCount++
                        deletedPaths.add(filePath)
                    }
                }
            }
        }

        // 2. Single MediaStore pass across Documents/Citra Docs
        try {
            val externalUri = android.provider.MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                android.provider.MediaStore.MediaColumns._ID,
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                android.provider.MediaStore.MediaColumns.DATA
            )
            context.contentResolver.query(externalUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)

                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getLong(idCol) else -1L
                    val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val data = if (dataCol >= 0) cursor.getString(dataCol) else null

                    if (name == null || !name.endsWith(".md", ignoreCase = true)) continue
                    val isInCitraDocs = (data != null && data.contains("Citra Docs", ignoreCase = true))
                    if (isInCitraDocs || targetFilenames.contains(name.lowercase()) || targetUuidsLower.any { name.contains(it, ignoreCase = true) }) {
                        val file = if (data != null) File(data) else null
                        if (matchesBatch(file, name) && id != -1L) {
                            try {
                                val deleteUri = android.content.ContentUris.withAppendedId(externalUri, id)
                                if (context.contentResolver.delete(deleteUri, null, null) > 0) {
                                    deletedCount++
                                }
                                if (file != null && file.exists()) {
                                    file.delete()
                                    deletedPaths.add(file.absolutePath)
                                }
                            } catch (_: Exception) {}
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Batch MediaStore deletion error (non-fatal)", e)
        }

        if (deletedPaths.isNotEmpty()) {
            try {
                MediaScannerConnection.scanFile(context, deletedPaths.distinct().toTypedArray(), null, null)
            } catch (_: Exception) {}
        }

        return deletedCount
    }

    /**
     * Deletes all files inside Documents/Citra Docs/ across all candidate storage targets and MediaStore.
     */
    fun deleteAllDocsFiles(context: Context): Int {
        var deletedCount = 0
        val deletedPaths = mutableListOf<String>()

        for (folder in getAllDocsFolders(context)) {
            if (!folder.exists() || !folder.isDirectory) continue
            val files = folder.listFiles() ?: continue
            for (f in files) {
                if (f.isFile) {
                    val path = f.absolutePath
                    if (f.delete() || !f.exists()) {
                        deletedCount++
                        deletedPaths.add(path)
                    }
                }
            }
        }

        try {
            val externalUri = android.provider.MediaStore.Files.getContentUri("external")
            val projection = mutableListOf(
                android.provider.MediaStore.MediaColumns._ID,
                android.provider.MediaStore.MediaColumns.DATA
            )
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                projection.add(android.provider.MediaStore.MediaColumns.RELATIVE_PATH)
            }
            context.contentResolver.query(externalUri, projection.toTypedArray(), null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns._ID)
                val dataCol = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)
                val relCol = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getLong(idCol) else -1L
                    val data = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val rel = if (relCol >= 0) cursor.getString(relCol) else null
                    val isInCitraDocs = (data != null && data.contains("Citra Docs", ignoreCase = true)) ||
                        (rel != null && rel.contains("Citra Docs", ignoreCase = true))
                    if (isInCitraDocs && id != -1L) {
                        try {
                            val deleteUri = android.content.ContentUris.withAppendedId(externalUri, id)
                            if (context.contentResolver.delete(deleteUri, null, null) > 0) {
                                deletedCount++
                            }
                            if (data != null) File(data).delete()
                        } catch (_: Exception) {}
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore Citra Docs cleanup error (non-fatal)", e)
        }

        if (deletedPaths.isNotEmpty()) {
            try {
                MediaScannerConnection.scanFile(context, deletedPaths.toTypedArray(), null, null)
            } catch (_: Exception) {}
        }

        return deletedCount
    }

    /**
     * Lists all .md files present in Documents/Citra Docs/
     */
    fun listAllMarkdownNotes(context: Context): List<File> {
        return try {
            val folder = getDocsFolder(context)
            folder.listFiles { file ->
                file.isFile && file.name.endsWith(".md", ignoreCase = true)
            }?.toList() ?: emptyList()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to list markdown notes", e)
            emptyList()
        }
    }

    /**
     * Converts various supported file formats (HTML, TXT, JSON, CITRADOC, TEX, MD) to clean Markdown.
     */
    fun convertContentToMarkdown(filename: String, rawText: String): String {
        val lower = filename.lowercase()
        return when {
            lower.endsWith(".html") || lower.endsWith(".htm") || rawText.trim().startsWith("<!DOCTYPE html", ignoreCase = true) || rawText.trim().startsWith("<html", ignoreCase = true) -> {
                convertHtmlToMarkdown(rawText)
            }
            lower.endsWith(".csv") -> {
                convertCsvToMarkdown(rawText)
            }
            lower.endsWith(".json") || lower.endsWith(".citradoc") -> {
                convertJsonToMarkdown(rawText)
            }
            lower.endsWith(".tex") -> {
                convertLatexToMarkdown(rawText)
            }
            lower.endsWith(".xml") -> {
                "```xml\n$rawText\n```"
            }
            else -> {
                // .md, .markdown, .txt, or other text formats
                rawText
            }
        }
    }

    private fun convertHtmlToMarkdown(html: String): String {
        var text = html
        // Remove scripts and styles
        text = text.replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), "")

        // Headers
        text = text.replace(Regex("<h1[^>]*>([\\s\\S]*?)</h1>", RegexOption.IGNORE_CASE)) { "# ${it.groupValues[1].trim()}\n\n" }
        text = text.replace(Regex("<h2[^>]*>([\\s\\S]*?)</h2>", RegexOption.IGNORE_CASE)) { "## ${it.groupValues[1].trim()}\n\n" }
        text = text.replace(Regex("<h3[^>]*>([\\s\\S]*?)</h3>", RegexOption.IGNORE_CASE)) { "### ${it.groupValues[1].trim()}\n\n" }
        text = text.replace(Regex("<h4[^>]*>([\\s\\S]*?)</h4>", RegexOption.IGNORE_CASE)) { "#### ${it.groupValues[1].trim()}\n\n" }

        // Bold & Italic
        text = text.replace(Regex("<(strong|b)[^>]*>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE)) { "**${it.groupValues[2]}**" }
        text = text.replace(Regex("<(em|i)[^>]*>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE)) { "*${it.groupValues[2]}*" }

        // Code
        text = text.replace(Regex("<pre[^>]*><code[^>]*>([\\s\\S]*?)</code></pre>", RegexOption.IGNORE_CASE)) { "\n```\n${it.groupValues[1].trim()}\n```\n" }
        text = text.replace(Regex("<code[^>]*>([\\s\\S]*?)</code>", RegexOption.IGNORE_CASE)) { "`${it.groupValues[1]}`" }

        // Lists
        text = text.replace(Regex("<li[^>]*>([\\s\\S]*?)</li>", RegexOption.IGNORE_CASE)) { "- ${it.groupValues[1].trim()}\n" }

        // Paragraphs & Line breaks
        text = text.replace(Regex("<p[^>]*>([\\s\\S]*?)</p>", RegexOption.IGNORE_CASE)) { "${it.groupValues[1].trim()}\n\n" }
        text = text.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        text = text.replace(Regex("<hr\\s*/?>", RegexOption.IGNORE_CASE), "\n---\n")

        // Blockquotes
        text = text.replace(Regex("<blockquote[^>]*>([\\s\\S]*?)</blockquote>", RegexOption.IGNORE_CASE)) { "> ${it.groupValues[1].trim()}\n\n" }

        // Strip remaining HTML tags
        text = text.replace(Regex("<[^>]+>"), "")

        // Unescape standard HTML entities
        text = text.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")

        return text.trim()
    }

    private fun convertCsvToMarkdown(csv: String): String {
        val lines = csv.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return csv
        val sb = StringBuilder()
        val firstLine = lines.first()
        val delimiter = if (firstLine.contains(";")) ";" else ","
        val headers = firstLine.split(delimiter).map { it.trim().removeSurrounding("\"") }
        sb.append("| ${headers.joinToString(" | ")} |\n")
        sb.append("| ${headers.joinToString(" | ") { "---" }} |\n")
        for (i in 1 until lines.size) {
            val cols = lines[i].split(delimiter).map { it.trim().removeSurrounding("\"") }
            sb.append("| ${cols.joinToString(" | ")} |\n")
        }
        return sb.toString().trim()
    }

    private fun convertJsonToMarkdown(json: String): String {
        val trimmed = json.trim()
        if (trimmed.startsWith("[")) {
            return try {
                val array = org.json.JSONArray(trimmed)
                val sb = StringBuilder()
                for (i in 0 until array.length()) {
                    val item = array.opt(i)
                    if (item is org.json.JSONObject) {
                        val title = item.optString("title", "Item ${i + 1}")
                        val content = item.optString("content", item.optString("body", item.toString(2)))
                        sb.append("### $title\n\n$content\n\n---\n\n")
                    } else {
                        sb.append("- $item\n")
                    }
                }
                sb.toString().trim()
            } catch (_: Exception) {
                "```json\n$json\n```"
            }
        }
        return try {
            val jsonObject = org.json.JSONObject(json)
            if (jsonObject.has("content")) {
                jsonObject.getString("content")
            } else if (jsonObject.has("body")) {
                jsonObject.getString("body")
            } else if (jsonObject.has("text")) {
                jsonObject.getString("text")
            } else {
                val sb = StringBuilder()
                val keys = jsonObject.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = jsonObject.opt(key)
                    sb.append("**$key:** $value\n\n")
                }
                sb.toString().trim()
            }
        } catch (_: Exception) {
            "```json\n$json\n```"
        }
    }

    private fun convertLatexToMarkdown(tex: String): String {
        var text = tex
        text = text.replace(Regex("\\\\section\\{([^}]+)\\}")) { "# ${it.groupValues[1]}\n\n" }
        text = text.replace(Regex("\\\\subsection\\{([^}]+)\\}")) { "## ${it.groupValues[1]}\n\n" }
        text = text.replace(Regex("\\\\subsubsection\\{([^}]+)\\}")) { "### ${it.groupValues[1]}\n\n" }
        text = text.replace(Regex("\\\\textbf\\{([^}]+)\\}")) { "**${it.groupValues[1]}**" }
        text = text.replace(Regex("\\\\textit\\{([^}]+)\\}")) { "*${it.groupValues[1]}*" }
        text = text.replace(Regex("\\\\item\\s+")) { "- " }
        text = text.replace(Regex("\\\\begin\\{itemize\\}|\\\\end\\{itemize\\}|\\\\begin\\{enumerate\\}|\\\\end\\{enumerate\\}"), "")
        return text.trim()
    }
}
