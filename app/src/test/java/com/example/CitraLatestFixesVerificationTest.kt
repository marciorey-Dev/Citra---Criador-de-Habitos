package com.example

import android.provider.CalendarContract
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import com.example.calendar.CalendarContractSyncEngine
import com.example.data.model.NoteDocumentType
import com.example.data.model.Task
import com.example.data.model.TaskPriority
import com.example.ui.screens.organization.notes.NotePreviewBlockKind
import com.example.ui.screens.organization.notes.NotePreviewParser
import com.example.ui.screens.organization.notes.ObsidianMarkdownEngine
import com.example.util.ExternalDocumentUriHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CitraLatestFixesVerificationTest {

    @Test
    fun `ppt and pptx support is completely removed`() {
        val ids = NoteDocumentType.entries.map { it.id }
        assertFalse(ids.contains("PPT"))
        assertFalse(ids.contains("PPTX"))
        assertEquals(NoteDocumentType.MARKDOWN, NoteDocumentType.fromId("PPT"))

        assertNull(
            ExternalDocumentUriHelper.detectExternalDocumentTypeFromMeta(
                displayName = "apresentacao.pptx",
                mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            )
        )
        assertNull(
            ExternalDocumentUriHelper.detectExternalDocumentTypeFromMeta(
                displayName = "aula.ppt",
                mimeType = "application/vnd.ms-powerpoint"
            )
        )
    }

    @Test
    fun `google calendar fallback intent defaults Citra tasks to orange`() {
        val task = Task(
            id = 42L,
            title = "Revisar entrega",
            category = "Trabalho",
            priority = TaskPriority.ALTA,
            dueDateTimestamp = System.currentTimeMillis() + 3_600_000L,
            syncToCalendar = true
        )
        val intent = CalendarContractSyncEngine.buildFallbackCalendarInsertIntent(task)
        assertEquals(
            CalendarContractSyncEngine.DEFAULT_CITRA_EVENT_COLOR,
            intent.getIntExtra(CalendarContract.Events.EVENT_COLOR, 0)
        )
        assertEquals(0xFFF4511E.toInt(), CalendarContractSyncEngine.DEFAULT_CITRA_EVENT_COLOR)

        val chosenKey = CalendarContractSyncEngine.findClosestOrangeColorKey(
            listOf(
                "1" to 0xFF7986CB.toInt(), // lavender
                "6" to 0xFFF4511E.toInt(), // tangerine orange
                "2" to 0xFF33B679.toInt()  // sage green
            )
        )
        assertEquals("6", chosenKey)
    }

    @Test
    fun `large note markdown live preview, cursor lookup, media guard and card parser stay fast`() {
        val largeMarkdown = buildString {
            append("# Nota Enorme\n")
            append("- [ ] Verificar sincronização\n")
            repeat(1_200) { idx ->
                append("Linha $idx com [link simples](https://example.com) e texto contínuo para testar desempenho sem travar.\n")
            }
            append("## Seção Final\n")
            append("**Negrito final** na última linha.")
        }
        assertTrue(largeMarkdown.length > 60_000)

        val cursorOffset = largeMarkdown.length - 10
        val lineInfo = ObsidianMarkdownEngine.findCursorLine(largeMarkdown, cursorOffset)
        assertTrue(lineInfo.lineContent.contains("Negrito final"))
        assertTrue(lineInfo.lineIndex >= 1_200)

        val mediaTokens = ObsidianMarkdownEngine.parseMediaTokens(largeMarkdown)
        assertTrue(mediaTokens.isEmpty())

        val startNs = System.nanoTime()
        val styled = ObsidianMarkdownEngine.buildLivePreviewAnnotatedString(
            text = largeMarkdown,
            selection = TextRange(cursorOffset),
            primaryColor = Color(0xFFFF6A00),
            textColor = Color.Black,
            isDarkBg = false,
            hasSelection = true
        )
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertEquals(largeMarkdown.length, styled.length)
        assertTrue("Expected fast live-preview styling (< 500ms), took ${elapsedMs}ms", elapsedMs < 500L)

        val previewElements = NotePreviewParser.parseElements(largeMarkdown, maxElements = 3)
        assertEquals(3, previewElements.size)
        assertEquals(NotePreviewBlockKind.HEADING, previewElements[0].kind)
        assertEquals(NotePreviewBlockKind.TASK_UNCHECKED, previewElements[1].kind)
    }
}
