package com.mxt.anitrend.ui

import android.text.Spanned
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.ui.markdown.createMarkwon
import io.noties.markwon.image.AsyncDrawableSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownMediaBoundaryTest {
    @Test
    fun adjacentMediaRetainSeparateImageAndPlaybackDestinations() {
        val rendered = renderMarkdown(
            "img250(https://images.example/first.png)webm(https://media.example/clip.mp4)" +
                "img50%(https://images.example/second.gif)youtube(https://www.youtube.com/watch?v=D0q0QeQbw9U)",
        )

        assertEquals(
            listOf(
                "https://images.example/first.png",
                "https://media.example/clip.mp4",
                "https://images.example/second.gif",
                "https://img.youtube.com/vi/D0q0QeQbw9U/hqdefault.jpg",
            ),
            rendered.getSpans(0, rendered.length, AsyncDrawableSpan::class.java)
                .sortedBy { rendered.getSpanStart(it) }
                .map { it.drawable.destination },
        )
    }

    @Test
    fun balancedParenthesesRemainInsideTheMediaDestination() {
        val rendered = renderMarkdown("before img250(https://images.example/cover_(alt).png) after")

        assertEquals(
            listOf("https://images.example/cover_(alt).png"),
            rendered.getSpans(0, rendered.length, AsyncDrawableSpan::class.java).map { it.drawable.destination },
        )
        assertFalse("the URL suffix must not leak into visible prose", rendered.toString().contains(".png)"))
        assertTrue(rendered.toString().contains("before"))
        assertTrue(rendered.toString().contains("after"))
    }

    @Test
    fun ordinaryMediaWordsDoNotHideLaterAttachments() {
        val rendered = renderMarkdown(
            "webm is supported; img250(https://images.example/a.png) " +
                "img is a tag; webm(https://media.example/a.mp4)",
        )

        assertEquals(
            listOf("https://images.example/a.png", "https://media.example/a.mp4"),
            rendered.getSpans(0, rendered.length, AsyncDrawableSpan::class.java)
                .sortedBy { rendered.getSpanStart(it) }
                .map { it.drawable.destination },
        )
        assertTrue(rendered.toString().contains("webm is supported;"))
        assertTrue(rendered.toString().contains("img is a tag;"))
    }

    private fun renderMarkdown(markdown: String): Spanned {
        lateinit var rendered: Spanned
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val markwon = createMarkwon(
                ApplicationProvider.getApplicationContext(),
                onLinkClick = { _, _ -> },
                onImageClick = { _, _ -> },
            )
            rendered = markwon.toMarkdown(markdown)
        }
        return rendered
    }
}
