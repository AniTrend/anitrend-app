package com.mxt.anitrend.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.composer.ComposerAttachment
import com.mxt.anitrend.ui.composer.ComposerContext
import com.mxt.anitrend.ui.composer.MarkdownComposer
import com.mxt.anitrend.ui.composer.markdownForAttachment
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import io.noties.markwon.Markwon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownComposerInputTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun stateBasedInputKeepsOwnerTextAndSelection() {
        val ownerValue = mutableStateOf(TextFieldValue("prefix suffix", selection = TextRange(7, 13)))
        val markwon = Markwon.create(context)

        composeRule.setContent {
            MaterialTheme {
                MarkdownComposer(
                    value = ownerValue.value,
                    onValueChange = { ownerValue.value = it },
                    markwon = markwon,
                    context = ComposerContext(heading = "Replying to Ada", replyTo = "Ada"),
                    onPickGif = {},
                )
            }
        }

        composeRule.onNodeWithText("prefix suffix").performTextInputSelection(TextRange(7, 13))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("prefix suffix").performTextInput("reply")
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals("prefix reply", ownerValue.value.text)
            assertEquals(TextRange(12), ownerValue.value.selection)
        }

        composeRule.onNodeWithText("prefix reply").performTextInputSelection(TextRange(7, 12))
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(context.getString(R.string.action_composer_format_bold)).performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals("prefix __reply__", ownerValue.value.text)
            assertEquals(TextRange(9, 14), ownerValue.value.selection)
        }
    }

    @Test
    fun previewFormattingPreservesSelectedTextForFurtherEditing() {
        val ownerValue = mutableStateOf(TextFieldValue("ABCDEFGH"))
        val markwon = Markwon.create(context)

        composeRule.setContent {
            MaterialTheme {
                MarkdownComposer(
                    value = ownerValue.value,
                    onValueChange = { ownerValue.value = it },
                    markwon = markwon,
                    context = ComposerContext(heading = "Post"),
                    onPickGif = {},
                )
            }
        }

        composeRule.onNodeWithText("ABCDEFGH").performClick()
        composeRule.onNodeWithText("ABCDEFGH").performTextInputSelection(TextRange(0, 2))
        composeRule.onNodeWithText(context.getString(R.string.action_preview)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.action_composer_format_bold)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.action_composer_write)).performClick()

        val editor = composeRule.onNodeWithText("__AB__CDEFGH")
        assertEquals(TextRange(2, 4), editor.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        editor.performTextInput("Z")
        composeRule.runOnIdle {
            assertEquals("__Z__CDEFGH", ownerValue.value.text)
            assertEquals(TextRange(3), ownerValue.value.selection)
        }
    }

    @Test
    fun previewRestoresSelectionInSharedEditorState() {
        val editorState = TextFieldState(initialText = "ABCDEFGH")
        val markwon = Markwon.create(context)

        composeRule.setContent {
            MaterialTheme {
                MarkdownComposer(
                    value = TextFieldValue("ABCDEFGH"),
                    onValueChange = {},
                    markwon = markwon,
                    context = ComposerContext(heading = "Reply", replyTo = "Ada"),
                    onPickGif = {},
                    editorState = editorState,
                )
            }
        }

        composeRule.onNodeWithText("ABCDEFGH").performClick()
        composeRule.onNodeWithText("ABCDEFGH").performTextInputSelection(TextRange(0, 2))
        composeRule.onNodeWithText(context.getString(R.string.action_preview)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.action_composer_write)).performClick()

        val editor = composeRule.onNodeWithText("ABCDEFGH")
        assertEquals(TextRange(0, 2), editor.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        editor.performTextInput("Z")
        composeRule.runOnIdle {
            assertEquals("ZCDEFGH", editorState.text.toString())
            assertEquals(TextRange(1), editorState.selection)
        }
    }

    @Test
    fun previewKeepsEmptyInputValidationVisible() {
        val markwon = Markwon.create(context)

        composeRule.setContent {
            MaterialTheme {
                MarkdownComposer(
                    value = TextFieldValue(),
                    onValueChange = {},
                    markwon = markwon,
                    context = ComposerContext(heading = "New activity"),
                    onPickGif = {},
                    onSubmit = {},
                )
            }
        }

        val error = context.getString(R.string.warning_empty_input)
        composeRule.onNodeWithText(context.getString(R.string.composer_post)).performClick()
        composeRule.onNodeWithText(error).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_preview)).performClick()
        composeRule.onNodeWithText(error).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_composer_write)).performClick()
        composeRule.onNodeWithText(error).assertIsDisplayed()
    }

    @Test
    fun attachmentDialogRestoresDraftAndSelectionBeforeInsertion() {
        val ownerValue = mutableStateOf(TextFieldValue("left right", selection = TextRange(5)))
        val restorationTester = StateRestorationTester(composeRule)
        val markwon: Markwon = Markwon.create(context)
        val url = "https://example.com"

        restorationTester.setContent {
            MaterialTheme {
                MarkdownComposer(
                    value = ownerValue.value,
                    onValueChange = { ownerValue.value = it },
                    markwon = markwon,
                    context = ComposerContext(heading = "Post"),
                    onPickGif = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.composer_add_link_description)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.text_enter_text)).performTextInput(url)
        composeRule.onNodeWithText(url).performTextInputSelection(TextRange(8, 10))
        composeRule.waitForIdle()

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(url).performTextInput("ZZ")
        composeRule.onNodeWithText(context.getString(R.string.Ok)).performClick()
        composeRule.waitForIdle()

        val markup = checkNotNull(markdownForAttachment(ComposerAttachment.Link, "https://ZZample.com"))
        composeRule.runOnIdle {
            assertEquals("left ${markup}right", ownerValue.value.text)
            assertEquals(TextRange(5 + markup.length), ownerValue.value.selection)
        }
    }

    @Test
    fun expandedReplyKeepsSubmitLabelReadableAtLargeTextScale() {
        val markwon = Markwon.create(context)
        val sendLabel = context.getString(R.string.action_send)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MaterialTheme {
                    Box(Modifier.width(360.dp)) {
                        MarkdownComposer(
                            value = TextFieldValue("Unsubmitted reply"),
                            onValueChange = {},
                            markwon = markwon,
                            context = ComposerContext(heading = "Reply", replyTo = "Ada"),
                            onPickGif = {},
                            onSubmit = {},
                        )
                    }
                }
            }
        }

        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(sendLabel, useUnmergedTree = true)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals("the primary action must not be squeezed between formatting tools", 1, layouts.single().lineCount)
    }

    @Test
    fun shortExpandedMessageKeepsInputReachableAbovePinnedSubmitAtLargeTextScale() {
        renderShortExpandedMessage(isEditing = false)

        composeRule.onNodeWithText("Unsent message").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_send)).assertIsDisplayed()
    }

    @Test
    fun shortExpandedEditKeepsCancelPinnedWhenInputScrollsIntoView() {
        renderShortExpandedMessage(isEditing = true)

        composeRule.onNodeWithText("Unsent message").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.Cancel)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_save)).assertIsDisplayed()
    }

    @Test
    fun inlineReplyShowsTheCompleteRecipientAtLargeTextScale() {
        val markwon = Markwon.create(context)
        val recipient = "ImoutoHeadpat"
        val identity = context.getString(R.string.composer_reply_to, recipient)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                AniTrendTheme {
                    // Match the real CommentFragment host's horizontal padding.
                    Box(Modifier.width(360.dp).padding(horizontal = 16.dp)) {
                        MarkdownComposer(
                            value = TextFieldValue("Unsent reply"),
                            onValueChange = {},
                            markwon = markwon,
                            context = ComposerContext(heading = "Reply", replyTo = recipient),
                            onPickGif = {},
                            onSubmit = {},
                            inline = true,
                        )
                    }
                }
            }
        }

        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(identity, useUnmergedTree = true)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(
            "the visible reply context must include the complete recipient",
            layouts.single().hasVisualOverflow,
        )
    }

    private fun renderShortExpandedMessage(isEditing: Boolean) {
        val markwon = Markwon.create(context)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MaterialTheme {
                    Box(Modifier.width(360.dp).height(320.dp)) {
                        MarkdownComposer(
                            value = TextFieldValue("Unsent message"),
                            onValueChange = {},
                            markwon = markwon,
                            context = ComposerContext(
                                heading = "Send a message to RoundChestnut",
                                recipient = "RoundChestnut",
                                isEditing = isEditing,
                            ),
                            onPickGif = {},
                            onSubmit = {},
                            onCancelEdit = {},
                        )
                    }
                }
            }
        }
    }
}
