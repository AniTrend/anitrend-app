package com.mxt.anitrend.ui.composer

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mxt.anitrend.model.entity.giphy.Gif
import com.mxt.anitrend.model.entity.giphy.Giphy
import com.mxt.anitrend.util.KeyUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarkdownComposerEditingTest {
    @Test
    fun `insertion replaces selection and places caret after inserted text`() {
        val value = TextFieldValue("say HELLO world", selection = TextRange(4, 9))

        val updated = insertAtSelection(value, "friend")

        assertEquals("say friend world", updated.text)
        assertEquals(TextRange(10), updated.selection)
        assertNull(updated.composition)
    }

    @Test
    fun `paired formatting wraps selection and keeps its selected range`() {
        val value = TextFieldValue("make bold", selection = TextRange(5, 9))

        val updated = applyMarkdownFormat(value, MarkdownFormatAction.Bold)

        assertEquals("make __bold__", updated.text)
        assertEquals(TextRange(7, 11), updated.selection)
    }

    @Test
    fun `paired formatting at caret leaves insertion point between tokens`() {
        val value = TextFieldValue("abcd", selection = TextRange(2))

        val updated = applyMarkdownFormat(value, MarkdownFormatAction.Bold)

        assertEquals("ab____cd", updated.text)
        assertEquals(TextRange(4), updated.selection)
    }

    @Test
    fun `prefix formatting inserts legacy token at selection start`() {
        val value = TextFieldValue("Text", selection = TextRange(0, 4))

        val updated = applyMarkdownFormat(value, MarkdownFormatAction.BulletList)

        assertEquals("- Text", updated.text)
        assertEquals(TextRange(2, 6), updated.selection)
    }

    @Test
    fun `formatting preserves a reversed selection instead of collapsing its anchor`() {
        val value = TextFieldValue("one two", selection = TextRange(7, 4))

        val updated = applyMarkdownFormat(value, MarkdownFormatAction.Bold)

        assertEquals("one __two__", updated.text)
        assertEquals(TextRange(9, 6), updated.selection)
    }

    @Test
    fun `GIF insertion uses the large downsample image transformation`() {
        val giphy = Giphy(
            id = "gif-1",
            title = "wave",
            images = hashMapOf(KeyUtil.GIPHY_LARGE_DOWN_SAMPLE to Gif(url = "https://giphy.example/wave.gif")),
        )

        assertEquals("img250(https://giphy.example/wave.gif)", giphyMarkup(giphy))
        assertNull(giphyMarkup(Giphy(id = "missing", title = "missing")))
    }

    @Test
    fun `IME content accepts only PNG or GIF with a remote link URI`() {
        assertEquals(
            "img250(https://images.example/wave.gif)",
            imageMarkupForIme(isPng = false, isGif = true, linkUri = "https://images.example/wave.gif"),
        )
        assertEquals(
            "img250(https://images.example/frame.png)",
            imageMarkupForIme(isPng = true, isGif = false, linkUri = "https://images.example/frame.png"),
        )
        assertNull(imageMarkupForIme(isPng = false, isGif = false, linkUri = "https://images.example/wave.gif"))
        assertNull(imageMarkupForIme(isPng = true, isGif = false, linkUri = "content://provider/local.png"))
        assertNull(imageMarkupForIme(isPng = false, isGif = true, linkUri = null))
    }

    @Test
    fun `remote IME image markup replaces the current selection`() {
        val value = TextFieldValue("before after suffix", selection = TextRange(7, 12))
        val markup = checkNotNull(
            imageMarkupForIme(
                isPng = true,
                isGif = false,
                linkUri = "https://images.example/frame.png",
            ),
        )

        val updated = insertAtSelection(value, markup)

        assertEquals("before $markup suffix", updated.text)
        assertEquals(TextRange(7 + markup.length), updated.selection)
        assertNull(updated.composition)
    }

    @Test
    fun `state based composer bridge synchronizes owner text and selection`() {
        val state = TextFieldState()
        val ownerValue = TextFieldValue("draft text", selection = TextRange(2, 7))

        state.updateFrom(ownerValue)

        assertEquals(ownerValue, state.toTextFieldValue())
    }
}
