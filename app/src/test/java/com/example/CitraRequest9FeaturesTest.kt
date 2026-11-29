package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.backup.FinanceNoteMarkdownEngine
import com.example.data.backup.FinancePeriodWindow
import com.example.data.model.FinanceLinkFrequency
import com.example.data.model.FinanceLinkWriteMode
import com.example.data.model.FinanceNoteLink
import com.example.data.model.Habit
import com.example.data.model.getFrequencyLabel
import com.example.data.model.isScheduledForDate
import com.example.ui.screens.organization.notes.AudioBlock
import com.example.ui.screens.organization.notes.ImageBlock
import com.example.ui.screens.organization.notes.ObsidianMarkdownEngine
import com.example.ui.screens.organization.notes.PaperNotePalette
import com.example.ui.screens.organization.notes.SmoothMarkdownConverter
import com.example.ui.screens.organization.notes.ToggleBlock
import com.example.util.InlineMarkdownHelper
import com.example.util.LatexFormulaRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CitraRequest9FeaturesTest {

    @Test
    fun `complex chained mathbf physics latex renders cleanly without raw commands`() {
        val rawFormula = """\mathbf{F_{Rx} \approx +157,1\text{ N}}\mathbf{F_{Ry} \approx -187,4\text{ N}}"""
        val rendered = LatexFormulaRenderer.renderFormulaToText(rawFormula)

        assertFalse("Should not leak raw \\mathbf: $rendered", rendered.contains("\\mathbf"))
        assertFalse("Should not leak raw \\approx: $rendered", rendered.contains("\\approx"))
        assertFalse("Should not leak raw \\text: $rendered", rendered.contains("\\text"))
        assertTrue("Should contain approx symbol: $rendered", rendered.contains("≈"))
        assertTrue("Should contain +157,1: $rendered", rendered.contains("+157,1"))
        assertTrue("Should contain -187,4: $rendered", rendered.contains("-187,4"))

        val inline = InlineMarkdownHelper.parseInlineFormatting("Resultado: $rawFormula e \\(E = mc^2\\)", isDark = false)
        assertFalse("Inline formatting should parse bare \\mathbf and \\(...\\)", inline.text.contains("\\mathbf"))
        assertFalse("Inline formatting should parse \\(...\\)", inline.text.contains("\\("))
        assertTrue(inline.text.contains("≈"))
    }

    @Test
    fun `SmoothMarkdownConverter preserves images and audio nested inside collapsible ToggleBlock`() {
        val md = """
            <details>
            <summary>Anexos da aula</summary>

            ![Diagrama de Forças|50%|center](media/diagram.png)
            ![audio:Explicação do Professor](media/audio.m4a)

            </details>
        """.trimIndent()

        val blocks = SmoothMarkdownConverter.markdownToBlocks(md)
        assertEquals(1, blocks.size)
        val toggle = blocks[0] as ToggleBlock
        assertEquals("Anexos da aula", toggle.title)
        val nestedBlocks = SmoothMarkdownConverter.markdownToBlocks(toggle.content)
        assertTrue("Toggle should contain nested ImageBlock", nestedBlocks.any { it is ImageBlock && it.url == "media/diagram.png" })
        assertTrue("Toggle should contain nested AudioBlock", nestedBlocks.any { it is AudioBlock && it.url == "media/audio.m4a" })

        val roundTripped = SmoothMarkdownConverter.blocksToMarkdown(blocks)
        assertTrue(roundTripped.contains("![Diagrama de Forças|50%|center](media/diagram.png)"))
        assertTrue(roundTripped.contains("Explicação do Professor"))
        assertTrue(roundTripped.contains("media/audio.m4a"))
    }

    @Test
    fun `media token builders and replacer preserve spaces in titles and captions`() {
        val originalMd = "Intro\n![audio:Aula|loop](audio/a1.m4a)\n![Capa|100%|center](img/p1.jpg)\nFim"
        val tokens = ObsidianMarkdownEngine.parseMediaTokens(originalMd)
        assertEquals(2, tokens.size)

        val audioTok = tokens[0]
        assertTrue(audioTok.isAudio)
        val updatedAudioToken = ObsidianMarkdownEngine.buildUpdatedAudioToken(
            audioTok,
            newTitle = "Resumo de Física Aplicada"
        )
        assertEquals("![audio:Resumo de Física Aplicada|loop](audio/a1.m4a)", updatedAudioToken)

        val afterAudio = ObsidianMarkdownEngine.replaceMediaTokenAt(originalMd, audioTok, updatedAudioToken)
        assertTrue(afterAudio.contains("Resumo de Física Aplicada"))

        val imgTok = ObsidianMarkdownEngine.parseMediaTokens(afterAudio)[1]
        val updatedImgToken = ObsidianMarkdownEngine.buildUpdatedImageToken(
            imgTok,
            newAlt = "Figura 1 com espaços"
        )
        assertEquals("![Figura 1 com espaços|center|100%](img/p1.jpg)", updatedImgToken)
    }

    @Test
    fun `PaperNotePalette exposes full color list and propagates custom theme primary for DEFAULT`() {
        val all = PaperNotePalette.allOptions
        assertTrue("Expected full Citra palette options (>= 25), got ${all.size}", all.size >= 25)
        assertEquals("Palette keys must be distinct", all.size, all.map { it.key }.distinct().size)

        val customPrimary = Color(0xFF123456)
        val resolvedDefault = PaperNotePalette.findColorOption(null, appThemePrimary = customPrimary)
        assertEquals("DEFAULT", resolvedDefault.key)
        assertEquals(customPrimary, resolvedDefault.primaryColor)
    }

    @Test
    fun `habit frequency scheduling handles ALL, ALTERNATE, WEEKENDS, and specific days`() {
        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 1, 10, 0, 0) // Sunday = 1
            set(Calendar.MILLISECOND, 0)
        }
        val createdMillis = baseCal.timeInMillis

        val altHabit = Habit(title = "Corrida", frequencyDays = "ALTERNATE", createdAt = createdMillis)
        assertEquals("Dia sim, dia não", altHabit.getFrequencyLabel())

        val day0 = (baseCal.clone() as Calendar)
        val day1 = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        val day2 = (baseCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 2) }
        assertTrue(altHabit.isScheduledForDate("2026-11-01", day0))
        assertFalse(altHabit.isScheduledForDate("2026-11-02", day1))
        assertTrue(altHabit.isScheduledForDate("2026-11-03", day2))

        val weekendHabit = Habit(title = "Leitura", frequencyDays = "1,7", createdAt = createdMillis)
        assertEquals("Fins de semana", weekendHabit.getFrequencyLabel())
        assertTrue(weekendHabit.isScheduledForDate("2026-11-01", day0)) // Sunday
        assertFalse(weekendHabit.isScheduledForDate("2026-11-02", day1)) // Monday

        val customHabit = Habit(title = "Treino", frequencyDays = "2,4,6", createdAt = createdMillis)
        assertEquals("Seg, Qua, Sex", customHabit.getFrequencyLabel())
        assertTrue(customHabit.isScheduledForDate("2026-11-02", day1)) // Monday = 2
    }

    @Test
    fun `finance note update merges rows into existing table without duplicating headers`() {
        val link = FinanceNoteLink(
            id = "link-1",
            noteId = 1L,
            noteUuid = "uuid-1",
            blockId = "blk-1",
            frequency = FinanceLinkFrequency.MONTHLY.id,
            writeMode = FinanceLinkWriteMode.REPLACE_BLOCK.id
        )
        val window = FinancePeriodWindow(0L, 1000L, "Novembro 2026", "2026-11")

        val initialMarkdown = """
            ### Despesas Obrigatórias
            | Item | Quantidade | Valor Unit. | Valor Total |
            |---|---|---|---|
            | **Aluguel** | 1 | 50.000 Kz | 50.000 Kz |
            | **Internet** | 1 | 10.000 Kz | 10.000 Kz |
        """.trimIndent()

        val updatedIncoming = """
            ### Despesas Obrigatórias
            | Item | Quantidade | Valor Unit. | Valor Total |
            |---|---|---|---|
            | **Aluguel** | 1 | 55.000 Kz | 55.000 Kz |
            | **Energia** | 1 | 8.000 Kz | 8.000 Kz |
        """.trimIndent()

        val merged = FinanceNoteMarkdownEngine.replaceOrInsertManagedBlock(
            originalContent = initialMarkdown,
            link = link,
            innerMarkdown = updatedIncoming,
            periodWindow = window
        )

        val headerMatches = Regex("### Despesas Obrigatórias").findAll(merged).count()
        assertEquals("Must not duplicate section/table", 1, headerMatches)
        assertTrue("Aluguel should update to new value", merged.contains("55.000 Kz"))
        assertFalse("Old Aluguel value should be replaced", merged.contains("50.000 Kz"))
        assertTrue("Existing untouched Internet row should be preserved", merged.contains("Internet"))
        assertTrue("New Energia row should be added", merged.contains("Energia"))
    }
}
