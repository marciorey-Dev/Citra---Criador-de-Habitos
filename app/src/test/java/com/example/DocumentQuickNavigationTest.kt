package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.model.NoteDocumentType
import com.example.ui.screens.organization.notes.DocumentHeadingItem
import com.example.ui.screens.organization.notes.DocumentPageNavItem
import com.example.ui.screens.organization.notes.DocumentPagesAndHeadingsMenus
import com.example.ui.screens.organization.notes.DocumentQuickNavRail
import com.example.ui.screens.organization.notes.computeHeadingPreviewWindow
import com.example.ui.screens.organization.notes.extractMarkdownHeadings
import com.example.ui.screens.organization.notes.resolveActiveHeadingId
import com.example.util.EbookComicEngine
import com.example.util.EbookDocument
import com.example.util.EbookPageContent
import com.example.util.EbookParagraph
import com.example.util.PdfDocumentEngine
import com.example.util.PdfStyledSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DocumentQuickNavigationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `extractMarkdownHeadings parses headings and summary tags while ignoring fenced code blocks`() {
        val md = """
            # **Introdução** Principal
            Texto comum de abertura.

            ```kotlin
            # Este comentário no código não é um título
            fun demo() = Unit
            ```

            ## Seção [com link](https://example.com)
            <details><summary>Detalhes Técnicos</summary>
            Conteúdo interno
            </details>
            ### Subtítulo Final
        """.trimIndent()

        val headings = extractMarkdownHeadings(md)
        assertEquals(4, headings.size)
        assertEquals("Introdução Principal", headings[0].title)
        assertEquals(1, headings[0].level)
        assertEquals(0, headings[0].charOffset)

        assertEquals("Seção com link", headings[1].title)
        assertEquals(2, headings[1].level)

        assertEquals("Detalhes Técnicos", headings[2].title)
        assertEquals(3, headings[2].level)

        assertEquals("Subtítulo Final", headings[3].title)
        assertEquals(3, headings[3].level)
        assertTrue(headings[3].charOffset > headings[2].charOffset)
    }

    @Test
    fun `resolveActiveHeadingId illuminates specific heading when dragging near it and dims in gaps`() {
        val headings = listOf(
            DocumentHeadingItem(id = "h1", title = "Capítulo 1", level = 1, scrollFraction = 0.05f),
            DocumentHeadingItem(id = "h2", title = "Capítulo 2", level = 1, scrollFraction = 0.50f),
            DocumentHeadingItem(id = "h3", title = "Capítulo 3", level = 1, scrollFraction = 0.92f)
        )

        // While dragging in an intermediate gap, no title is highlighted (all stay low opacity)
        assertNull(resolveActiveHeadingId(headings, scrollFraction = 0.28f, isDragging = true))

        // While dragging right onto Capítulo 2, it illuminates (100% opacity)
        assertEquals("h2", resolveActiveHeadingId(headings, scrollFraction = 0.51f, isDragging = true))

        // When reading/scrolling normally at 0.62, Capítulo 2 stays active section
        assertEquals("h2", resolveActiveHeadingId(headings, scrollFraction = 0.62f, isDragging = false))
    }

    @Test
    fun `computeHeadingPreviewWindow slides around target scroll fraction`() {
        val headings = (0 until 20).map { idx ->
            DocumentHeadingItem(
                id = "h_$idx",
                title = "Título $idx",
                level = 1,
                scrollFraction = idx / 19f
            )
        }

        val midWindow = computeHeadingPreviewWindow(headings, targetFraction = 0.5f, maxItems = 6)
        assertEquals(6, midWindow.size)
        assertTrue(midWindow.any { it.id == "h_9" || it.id == "h_10" })
        assertEquals("h_19", computeHeadingPreviewWindow(headings, targetFraction = 1f, maxItems = 6).last().id)
        assertEquals("h_0", computeHeadingPreviewWindow(headings, targetFraction = 0f, maxItems = 6).first().id)
    }

    @Test
    fun `pdf extractHeadingsFromStructuredPages detects multi-page headings by font scale`() {
        val page1 = listOf(
            PdfStyledSegment("Capítulo 1: Fundamentos", xStart = 40f, xEnd = 300f, y = 80f, fontSize = 20f, isBold = true, pageNumber = 1),
            PdfStyledSegment("Este é o corpo de texto normal do documento com várias palavras para definir o tamanho padrão da fonte.", xStart = 40f, xEnd = 520f, y = 120f, fontSize = 11f, pageNumber = 1),
            PdfStyledSegment("Mais texto de corpo comum na primeira página do PDF.", xStart = 40f, xEnd = 480f, y = 140f, fontSize = 11f, pageNumber = 1)
        )
        val page2 = listOf(
            PdfStyledSegment("1.1 Arquitetura Limpa", xStart = 40f, xEnd = 260f, y = 90f, fontSize = 15f, isBold = true, pageNumber = 2),
            PdfStyledSegment("Explicação detalhada do módulo de leitura rápida.", xStart = 40f, xEnd = 480f, y = 125f, fontSize = 11f, pageNumber = 2)
        )

        val entries = PdfDocumentEngine.extractHeadingsFromStructuredPages(listOf(page1, page2))
        assertEquals(2, entries.size)
        assertEquals("Capítulo 1: Fundamentos", entries[0].title)
        assertEquals(0, entries[0].pageIndex)
        assertEquals("1.1 Arquitetura Limpa", entries[1].title)
        assertEquals(1, entries[1].pageIndex)
    }

    @Test
    fun `ebook extractHeadings extracts html headings and heuristic chapter lines`() {
        // Synthetic minimal EPUB with two HTML chapters
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun add(path: String, text: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            add(
                "META-INF/container.xml",
                """<?xml version="1.0"?><container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>"""
            )
            add(
                "OEBPS/content.opf",
                """
                <?xml version="1.0"?>
                <package>
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Livro Teste</dc:title>
                    <dc:creator>Autor Teste</dc:creator>
                  </metadata>
                  <manifest>
                    <item id="c1" href="chap1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="c2" href="chap2.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine>
                    <itemref idref="c1"/>
                    <itemref idref="c2"/>
                  </spine>
                </package>
                """.trimIndent()
            )
            add("OEBPS/chap1.xhtml", "<html><body><h1>Prólogo</h1><p>Era uma vez no sistema.</p></body></html>")
            add("OEBPS/chap2.xhtml", "<html><body><h2>Capítulo 2: A Jornada</h2><p>Continuação detalhada da história.</p></body></html>")
        }

        val epubDoc = EbookComicEngine.buildParsedFromBytes(baos.toByteArray(), NoteDocumentType.EPUB, "Fallback")
        val epubHeadings = EbookComicEngine.extractHeadings(epubDoc)
        assertEquals(2, epubHeadings.size)
        assertEquals("Prólogo", epubHeadings[0].title)
        assertEquals(1, epubHeadings[0].level)
        assertEquals("Capítulo 2: A Jornada", epubHeadings[1].title)
        assertEquals(2, epubHeadings[1].level)

        // Heuristic fallback for plain text / MOBI-like pages without HTML heading flags
        val plainDoc = EbookDocument(
            title = "Crônicas",
            author = "",
            docType = NoteDocumentType.MOBI,
            pages = listOf(
                EbookPageContent.TextPage(
                    listOf(
                        EbookParagraph("Capítulo 1: Início"),
                        EbookParagraph("Parágrafo normal longo com texto corrido.")
                    )
                )
            )
        )
        val heuristicHeadings = EbookComicEngine.extractHeadings(plainDoc)
        assertEquals(1, heuristicHeadings.size)
        assertEquals("Capítulo 1: Início", heuristicHeadings[0].title)
        assertEquals(0, heuristicHeadings[0].pageIndex)
    }

    @Test
    fun `reader pages and titles menus render before zoom and jump to selected page or title`() {
        val pages = listOf(
            DocumentPageNavItem(0, "Página 1", "Capa"),
            DocumentPageNavItem(1, "Página 2", "Capítulo 1"),
            DocumentPageNavItem(2, "Página 3")
        )
        val headings = listOf(
            DocumentHeadingItem("h1", "Introdução", level = 1, scrollFraction = 0.0f, pageIndex = 0),
            DocumentHeadingItem("h2", "Capítulo 1: Início", level = 1, scrollFraction = 0.5f, pageIndex = 1)
        )
        var selectedPage by mutableIntStateOf(0)
        var selectedHeading by mutableStateOf<DocumentHeadingItem?>(null)

        composeTestRule.setContent {
            MaterialTheme {
                DocumentPagesAndHeadingsMenus(
                    pages = pages,
                    currentPageIndexZeroBased = selectedPage,
                    headings = headings,
                    activeHeadingId = headings.first().id,
                    onSelectPage = { selectedPage = it },
                    onSelectHeading = { selectedHeading = it }
                )
            }
        }

        // Open Pages menu and tap Página 3
        composeTestRule.onNodeWithTag("reader_pages_menu_btn").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reader_pages_dropdown_list").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reader_page_row_2").performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, selectedPage)

        // Open Titles menu and tap Capítulo 1: Início
        composeTestRule.onNodeWithTag("reader_titles_menu_btn").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reader_titles_dropdown_list").assertIsDisplayed()
        composeTestRule.onNodeWithText("Capítulo 1: Início").performClick()
        composeTestRule.waitForIdle()
        assertEquals("h2", selectedHeading?.id)
    }

    @Test
    fun `quick nav rail starts collapsed with indicator and expands or collapses on click`() {
        val headings = listOf(
            DocumentHeadingItem("h1", "Abertura", level = 1, scrollFraction = 0.0f),
            DocumentHeadingItem("h2", "Meio do Texto", level = 2, scrollFraction = 0.5f),
            DocumentHeadingItem("h3", "Conclusão", level = 1, scrollFraction = 1.0f)
        )
        var scrollFraction by mutableFloatStateOf(0f)

        composeTestRule.setContent {
            MaterialTheme {
                DocumentQuickNavRail(
                    headings = headings,
                    currentScrollFraction = scrollFraction,
                    activeHeadingId = resolveActiveHeadingId(headings, scrollFraction, isDragging = false),
                    pageStatusLabel = null,
                    onScrubToFraction = {},
                    onSelectHeading = {}
                )
            }
        }

        // Starts collapsed into compact indicator pill ("1/3"), full menu hidden
        composeTestRule.onNodeWithTag("quick_nav_collapsed_icon").assertIsDisplayed()
        composeTestRule.onNodeWithText("1/3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_nav_title_preview_card").assertDoesNotExist()

        // Scroll updates indicator text ("2/3") without auto-expanding the full menu
        scrollFraction = 0.50f
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("2/3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_nav_title_preview_card").assertDoesNotExist()

        // Clicking collapsed icon expands full menu with headings & collapse button
        composeTestRule.onNodeWithTag("quick_nav_collapsed_icon").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_nav_title_preview_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Meio do Texto").assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_nav_collapse_btn").assertIsDisplayed()

        // Clicking collapse button returns to collapsed indicator
        composeTestRule.onNodeWithTag("quick_nav_collapse_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_nav_title_preview_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("quick_nav_collapsed_icon").assertIsDisplayed()
    }
}
