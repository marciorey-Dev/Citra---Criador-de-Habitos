package com.example

import android.app.Application
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.Category
import com.example.data.model.Note
import com.example.ui.screens.organization.notes.FullScreenNoteEditor
import com.example.ui.screens.organization.notes.NoteEditorMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NoteMediaEditorCrashRegressionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `opening note with image and audio in edit mode does not crash on inactive text segments`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val imgFile = File(app.filesDir, "test_img.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val audioFile = File(app.filesDir, "test_audio.m4a").apply { writeBytes(byteArrayOf(5, 6, 7, 8)) }

        val note = Note(
            id = 42L,
            title = "Nota com Mídia",
            content = """
                Parágrafo inicial antes da imagem
                ![Foto de capa|100%|center](${imgFile.absolutePath})
                Texto intermediário
                [audio:Explicação da aula](${audioFile.absolutePath})
                Parágrafo final
            """.trimIndent(),
            category = "Geral"
        )

        composeTestRule.setContent {
            MaterialTheme {
                FullScreenNoteEditor(
                    initialNote = note,
                    categories = listOf(Category(name = "Geral", emoji = "📝")),
                    initialMode = NoteEditorMode.LIVE_PREVIEW,
                    onSaveAndClose = { _, _, _, _, _, _, _, _ -> }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("obsidian_image_name_label").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("obsidian_audio_play_pause_btn").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("obsidian_live_preview_editor").performScrollTo().assertIsDisplayed()

        imgFile.delete()
        audioFile.delete()
    }

    @Test
    fun `inserting media token live while editing and switching between reading and edit modes does not crash`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val imgFile = File(app.filesDir, "inserted_live.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

        val note = Note(
            id = 43L,
            title = "Inserção ao Vivo",
            content = "Texto existente antes da mídia",
            category = "Geral"
        )

        composeTestRule.setContent {
            MaterialTheme {
                FullScreenNoteEditor(
                    initialNote = note,
                    categories = listOf(Category(name = "Geral", emoji = "📝")),
                    initialMode = NoteEditorMode.LIVE_PREVIEW,
                    onSaveAndClose = { _, _, _, _, _, _, _, _ -> }
                )
            }
        }

        composeTestRule.waitForIdle()
        // Typing a full media token dynamically triggers editorSegments splitting while cursor moves past segment 0
        composeTestRule.onNodeWithTag("obsidian_live_preview_editor")
            .performTextInput("\n![Legenda teste|100%|center](${imgFile.absolutePath})\nTexto após")

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("obsidian_image_name_label").performScrollTo().assertIsDisplayed()

        // Switch to Reading mode and return via Reading mode Edit FAB
        composeTestRule.onNodeWithText("Edição").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reading_mode_edit_fab").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("obsidian_live_preview_editor").performScrollTo().assertIsDisplayed()

        imgFile.delete()
    }

    @Test
    fun `list and checklist live preview styling keeps cursor on current line instead of breaking below`() {
        val sample = "- [ ] Tarefa pendente\n- Item comum\n1. Item numerado\nParágrafo normal"
        var capturedLayout: androidx.compose.ui.text.TextLayoutResult? = null
        val checklistCursorOffset = "- [ ] Tarefa pendente".length
        val bulletCursorOffset = "- [ ] Tarefa pendente\n- Item comum".length
        val orderedCursorOffset = "- [ ] Tarefa pendente\n- Item comum\n1. Item numerado".length

        val styled = com.example.ui.screens.organization.notes.ObsidianMarkdownEngine.buildLivePreviewAnnotatedString(
            text = sample,
            selection = androidx.compose.ui.text.TextRange(checklistCursorOffset),
            primaryColor = androidx.compose.ui.graphics.Color(0xFFEA580C),
            textColor = androidx.compose.ui.graphics.Color.Black,
            isDarkBg = false
        )

        composeTestRule.setContent {
            androidx.compose.material3.Text(
                text = styled,
                onTextLayout = { capturedLayout = it }
            )
        }
        composeTestRule.waitForIdle()

        val layout = capturedLayout!!
        org.junit.Assert.assertEquals("4 logical lines must lay out as 4 lines without phantom breaks", 4, layout.lineCount)
        org.junit.Assert.assertEquals(0, layout.getLineForOffset(checklistCursorOffset))
        org.junit.Assert.assertEquals(1, layout.getLineForOffset(bulletCursorOffset))
        org.junit.Assert.assertEquals(2, layout.getLineForOffset(orderedCursorOffset))
    }
}
