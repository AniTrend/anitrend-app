package com.mxt.anitrend.ui.composer

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mxt.anitrend.model.entity.giphy.Giphy
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.markdown.MarkDownUtil
import java.net.URI

internal enum class MarkdownFormatAction(
    val token: String,
    val isPaired: Boolean,
) {
    Bold(KeyUtil.MD_BOLD, true),
    Italic(KeyUtil.MD_ITALIC, true),
    Strike(KeyUtil.MD_STRIKE, true),
    NumberedList(KeyUtil.MD_NUMBER, false),
    BulletList(KeyUtil.MD_BULLET, false),
    Heading(KeyUtil.MD_HEADING, false),
    Center(KeyUtil.MD_CENTER_ALIGN, true),
    Quote(KeyUtil.MD_QUOTE, false),
    Code(KeyUtil.MD_CODE, true),
}

internal enum class ComposerAttachment {
    Link,
    Image,
    Youtube,
    Webm,
}

/** Replaces the current selection and leaves the caret immediately after the inserted markup. */
internal fun insertAtSelection(
    value: TextFieldValue,
    insertion: String,
): TextFieldValue {
    val start = value.selection.min.coerceIn(0, value.text.length)
    val end = value.selection.max.coerceIn(start, value.text.length)
    val next = buildString(value.text.length - (end - start) + insertion.length) {
        append(value.text, 0, start)
        append(insertion)
        append(value.text, end, value.text.length)
    }
    return value.copy(
        text = next,
        selection = TextRange(start + insertion.length),
        composition = null,
    )
}

/** Applies the editor's legacy KeyUtil operation without losing the selected text or caret. */
internal fun applyMarkdownFormat(
    value: TextFieldValue,
    action: MarkdownFormatAction,
): TextFieldValue {
    val start = value.selection.min.coerceIn(0, value.text.length)
    val end = value.selection.max.coerceIn(start, value.text.length)
    val reversed = value.selection.start > value.selection.end
    val selected = value.text.substring(start, end)
    val replacement = if (action.isPaired) {
        action.token + selected + action.token
    } else {
        action.token + selected
    }
    val next = buildString(value.text.length - (end - start) + replacement.length) {
        append(value.text, 0, start)
        append(replacement)
        append(value.text, end, value.text.length)
    }
    val selection = if (start == end && action.isPaired) {
        TextRange(start + action.token.length)
    } else {
        val selectedStart = start + action.token.length
        val selectedEnd = selectedStart + selected.length
        if (reversed) TextRange(selectedEnd, selectedStart) else TextRange(selectedStart, selectedEnd)
    }
    return value.copy(text = next, selection = selection, composition = null)
}

internal fun markdownForAttachment(
    attachment: ComposerAttachment,
    text: String,
): String? {
    if (text.isBlank()) return null
    return when (attachment) {
        ComposerAttachment.Link -> MarkDownUtil.convertLink(text)
        ComposerAttachment.Image -> MarkDownUtil.convertImage(text)
        ComposerAttachment.Youtube -> MarkDownUtil.convertYoutube(text)
        ComposerAttachment.Webm -> MarkDownUtil.convertVideo(text)
    }
}

/** Uses only the public link supplied by an IME; local content URIs are never serialized. */
internal fun imageMarkupForIme(
    isPng: Boolean,
    isGif: Boolean,
    linkUri: String?,
): String? {
    if ((!isPng && !isGif) || linkUri.isNullOrBlank()) return null
    val uri = runCatching { URI(linkUri) }.getOrNull() ?: return null
    val scheme = uri.scheme ?: return null
    if ((!scheme.equals("http", ignoreCase = true) && !scheme.equals("https", ignoreCase = true)) || uri.host.isNullOrBlank()) {
        return null
    }
    return MarkDownUtil.convertImage(linkUri)
}

internal fun giphyMarkup(giphy: Giphy): String? = giphy.images[KeyUtil.GIPHY_LARGE_DOWN_SAMPLE]
    ?.url
    ?.takeIf(String::isNotBlank)
    ?.let(MarkDownUtil::convertImage)

/** Bridges the state-based editor snapshot to the existing SavedStateHandle-friendly owner value. */
internal fun TextFieldState.toTextFieldValue(): TextFieldValue = TextFieldValue(
    text = text.toString(),
    selection = selection,
    composition = composition,
)

/**
 * Applies owner-controlled text and selection changes without touching an active IME composition
 * when the draft itself has not changed. The IME owns composition and it is not process-restorable.
 */
internal fun TextFieldState.updateFrom(value: TextFieldValue) {
    if (text.toString() == value.text && selection == value.selection) return
    edit {
        if (toString() != value.text) replace(0, length, value.text)
        selection = value.selection
    }
}
