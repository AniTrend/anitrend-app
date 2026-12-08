package com.mxt.anitrend.ui.composer

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.markdown.MarkdownText
import io.noties.markwon.Markwon

/** Display context for the shared editor; operation identity remains with its feature owner. */
data class ComposerContext(
    val heading: String,
    val recipient: String? = null,
    val replyTo: String? = null,
    val isEditing: Boolean = false,
)

@OptIn(ExperimentalFoundationApi::class)
private val PngContentType = MediaType("image/png")

@OptIn(ExperimentalFoundationApi::class)
private val GifContentType = MediaType("image/gif")

/**
 * Controlled Markdown editor shared by feed, message, thread, shared-content and notes routes.
 * The feature owner supplies the draft and saves text/selection independently of this view.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MarkdownComposer(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    markwon: Markwon,
    context: ComposerContext,
    onPickGif: () -> Unit,
    modifier: Modifier = Modifier,
    onSubmit: (() -> Unit)? = null,
    isSubmitting: Boolean = false,
    onCancelEdit: (() -> Unit)? = null,
    onExpand: (() -> Unit)? = null,
    inline: Boolean = false,
    // Owners may share one state when the same draft appears in inline and expanded surfaces.
    editorState: TextFieldState? = null,
    contentBeforeEditor: @Composable (() -> Unit)? = null,
) {
    var preview by rememberSaveable { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var attachmentMenuExpanded by remember { mutableStateOf(false) }
    var attachmentDialogName by rememberSaveable { mutableStateOf<String?>(null) }
    var hasEmptyError by remember { mutableStateOf(false) }
    val textFieldState = editorState ?: rememberTextFieldState(value.text, value.selection)
    var selectionBeforePreview by remember(textFieldState) { mutableStateOf<TextRange?>(null) }
    val currentValue = rememberUpdatedState(value)
    val currentOnValueChange = rememberUpdatedState(onValueChange)

    val fieldValue = textFieldState.toTextFieldValue()
    val lastFieldValue = remember(textFieldState) { mutableStateOf(fieldValue) }
    val lastOwnerValue = remember(textFieldState) { mutableStateOf<TextFieldValue?>(null) }
    SideEffect {
        if (lastFieldValue.value != fieldValue) {
            hasEmptyError = false
            lastFieldValue.value = fieldValue
        }
        if (editorState == null) {
            val ownerValue = currentValue.value
            if (lastOwnerValue.value == null || ownerValue != lastOwnerValue.value) {
                textFieldState.updateFrom(ownerValue)
                lastOwnerValue.value = ownerValue
            } else if (fieldValue != ownerValue) {
                lastOwnerValue.value = fieldValue
                currentOnValueChange.value(fieldValue)
            }
        }
    }

    val updateValue: (TextFieldValue) -> Unit = { updated ->
        hasEmptyError = false
        textFieldState.updateFrom(updated)
        if (updated != currentValue.value) currentOnValueChange.value(updated)
    }
    // The departing text field collapses its selection on focus loss.
    LaunchedEffect(preview, textFieldState) {
        if (preview) {
            selectionBeforePreview?.let { selection ->
                if (textFieldState.selection != selection) {
                    updateValue(textFieldState.toTextFieldValue().copy(selection = selection))
                }
                selectionBeforePreview = null
            }
        }
    }
    val latestUpdateValue = rememberUpdatedState(updateValue)
    val imageReceiver = Modifier.contentReceiver(
        remember(textFieldState) {
            object : ReceiveContentListener {
                override fun onReceive(transferableContent: TransferableContent): TransferableContent? {
                    if (transferableContent.source != TransferableContent.Source.Keyboard) {
                        return transferableContent
                    }
                    val isPng = transferableContent.hasMediaType(PngContentType)
                    val isGif = transferableContent.hasMediaType(GifContentType)
                    if (!isPng && !isGif) return transferableContent
                    val linkUri = transferableContent.platformTransferableContent?.linkUri?.toString()
                    val markup = imageMarkupForIme(isPng, isGif, linkUri) ?: return transferableContent

                    // The private content URI is not read; therefore no temporary URI grant is acquired or retained.
                    var inserted = false
                    return transferableContent.consume { item ->
                        if (inserted || item.uri == null) {
                            false
                        } else {
                            latestUpdateValue.value(
                                insertAtSelection(textFieldState.toTextFieldValue(), markup),
                            )
                            inserted = true
                            true
                        }
                    }
                }
            }
        },
    )

    val submitHandler = onSubmit
    val onSubmitClick = {
        if (!isSubmitting && submitHandler != null) {
            val current = textFieldState.toTextFieldValue()
            if (current.text.isBlank()) {
                hasEmptyError = true
            } else {
                hasEmptyError = false
                if (current != currentValue.value) currentOnValueChange.value(current)
                submitHandler()
            }
        }
    }

    if (inline) {
        InlineMarkdownComposer(
            context = context,
            textFieldState = textFieldState,
            isSubmitting = isSubmitting,
            hasEmptyError = hasEmptyError,
            imageReceiver = imageReceiver,
            onApplyFormat = { action -> if (!isSubmitting) updateValue(applyMarkdownFormat(textFieldState.toTextFieldValue(), action)) },
            onInsertAttachment = { attachment -> if (!isSubmitting) attachmentDialogName = attachment.name },
            onPickGif = { if (!isSubmitting) onPickGif() },
            onSubmit = onSubmitClick.takeIf { submitHandler != null },
            onExpand = onExpand,
            onCancelEdit = onCancelEdit.takeIf { context.isEditing },
            overflowExpanded = overflowExpanded,
            onOverflowExpandedChange = { overflowExpanded = it },
            attachmentMenuExpanded = attachmentMenuExpanded,
            onAttachmentMenuExpandedChange = { attachmentMenuExpanded = it },
            modifier = modifier,
        )
    } else {
        ExpandedMarkdownComposer(
            context = context,
            textFieldState = textFieldState,
            markwon = markwon,
            preview = preview,
            isSubmitting = isSubmitting,
            hasEmptyError = hasEmptyError,
            imageReceiver = imageReceiver,
            onPreviewChange = { showPreview ->
                if (showPreview && !preview) {
                    selectionBeforePreview = textFieldState.selection.takeUnless { it.collapsed }
                }
                preview = showPreview
            },
            onApplyFormat = { action -> if (!isSubmitting) updateValue(applyMarkdownFormat(textFieldState.toTextFieldValue(), action)) },
            onInsertAttachment = { attachment -> if (!isSubmitting) attachmentDialogName = attachment.name },
            onPickGif = { if (!isSubmitting) onPickGif() },
            onSubmit = onSubmitClick.takeIf { submitHandler != null },
            onCancelEdit = onCancelEdit.takeIf { context.isEditing },
            overflowExpanded = overflowExpanded,
            onOverflowExpandedChange = { overflowExpanded = it },
            attachmentMenuExpanded = attachmentMenuExpanded,
            onAttachmentMenuExpandedChange = { attachmentMenuExpanded = it },
            contentBeforeEditor = contentBeforeEditor,
            modifier = modifier,
        )
    }

    attachmentDialogName?.let { attachmentName ->
        val attachment = ComposerAttachment.valueOf(attachmentName)
        AttachmentDialog(
            attachment = attachment,
            onDismiss = { attachmentDialogName = null },
            onInsert = { markup ->
                updateValue(insertAtSelection(textFieldState.toTextFieldValue(), markup))
                attachmentDialogName = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun InlineMarkdownComposer(
    textFieldState: TextFieldState,
    context: ComposerContext,
    isSubmitting: Boolean,
    hasEmptyError: Boolean,
    imageReceiver: Modifier,
    onApplyFormat: (MarkdownFormatAction) -> Unit,
    onInsertAttachment: (ComposerAttachment) -> Unit,
    onPickGif: () -> Unit,
    onSubmit: (() -> Unit)?,
    onExpand: (() -> Unit)?,
    onCancelEdit: (() -> Unit)?,
    overflowExpanded: Boolean,
    onOverflowExpandedChange: (Boolean) -> Unit,
    attachmentMenuExpanded: Boolean,
    onAttachmentMenuExpandedChange: (Boolean) -> Unit,
    modifier: Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ComposerIdentity(context, inline = true, onCancelEdit = onCancelEdit)
            OutlinedTextField(
                state = textFieldState,
                enabled = !isSubmitting,
                modifier = Modifier.fillMaxWidth().then(imageReceiver),
                placeholder = {
                    Text(
                        stringResource(
                            if (context.replyTo != null) R.string.composer_reply_hint else R.string.text_hint_comment,
                        ),
                    )
                },
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 3),
                isError = hasEmptyError,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Default,
                ),
            )
            if (hasEmptyError) ComposerErrorText()
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val narrow = maxWidth < dimensionResource(R.dimen.composer_action_breakpoint)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    ComposerFormatButton(R.string.action_composer_format_bold, "B", onClick = { onApplyFormat(MarkdownFormatAction.Bold) })
                    ComposerFormatButton(R.string.action_composer_format_italic, "I", onClick = { onApplyFormat(MarkdownFormatAction.Italic) })
                    ComposerIconButton(
                        description = stringResource(R.string.composer_add_link_description),
                        icon = R.drawable.ic_link_white_24dp,
                        onClick = { onInsertAttachment(ComposerAttachment.Link) },
                    )
                    AttachMenuButton(
                        expanded = attachmentMenuExpanded,
                        onExpandedChange = onAttachmentMenuExpandedChange,
                        onInsertAttachment = onInsertAttachment,
                    )
                    if (!narrow) {
                        GifButton(onPickGif)
                    }
                    MoreActionsButton(
                        expanded = overflowExpanded,
                        onExpandedChange = onOverflowExpandedChange,
                        includeMedia = narrow,
                        onApplyFormat = onApplyFormat,
                        onInsertAttachment = onInsertAttachment,
                        onPickGif = onPickGif,
                        onExpand = onExpand.takeIf { narrow },
                    )
                    if (onExpand != null && !narrow) {
                        TextButton(
                            onClick = onExpand,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Text(stringResource(R.string.description_composer_expand))
                        }
                    }
                    if (onSubmit != null) {
                        SubmitButton(
                            isSubmitting = isSubmitting,
                            isEditing = context.isEditing,
                            isReply = context.replyTo != null || context.recipient != null,
                            compact = true,
                            onSubmit = onSubmit,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ExpandedMarkdownComposer(
    context: ComposerContext,
    textFieldState: TextFieldState,
    markwon: Markwon,
    preview: Boolean,
    isSubmitting: Boolean,
    hasEmptyError: Boolean,
    imageReceiver: Modifier,
    onPreviewChange: (Boolean) -> Unit,
    onApplyFormat: (MarkdownFormatAction) -> Unit,
    onInsertAttachment: (ComposerAttachment) -> Unit,
    onPickGif: () -> Unit,
    onSubmit: (() -> Unit)?,
    onCancelEdit: (() -> Unit)?,
    overflowExpanded: Boolean,
    onOverflowExpandedChange: (Boolean) -> Unit,
    attachmentMenuExpanded: Boolean,
    onAttachmentMenuExpandedChange: (Boolean) -> Unit,
    modifier: Modifier,
    contentBeforeEditor: @Composable (() -> Unit)?,
) {
    val bodyScrollState = rememberScrollState()
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            val bodyViewportHeight = maxHeight
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(bodyScrollState),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ComposerIdentity(context, inline = false, onCancelEdit = null)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !preview,
                        onClick = { onPreviewChange(false) },
                        label = { Text(stringResource(R.string.action_composer_write)) },
                    )
                    FilterChip(
                        selected = preview,
                        onClick = { onPreviewChange(true) },
                        label = { Text(stringResource(R.string.action_preview)) },
                    )
                }
                contentBeforeEditor?.invoke()
                if (preview) {
                    MarkdownText(
                        markdown = textFieldState.text.toString(),
                        markwon = markwon,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OutlinedTextField(
                        state = textFieldState,
                        enabled = !isSubmitting,
                        modifier = Modifier.fillMaxWidth().heightIn(max = bodyViewportHeight).then(imageReceiver),
                        placeholder = {
                            Text(
                                stringResource(
                                    if (context.replyTo != null) R.string.composer_reply_hint else R.string.text_hint_comment,
                                ),
                            )
                        },
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4),
                        isError = hasEmptyError,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Default,
                        ),
                    )
                }
            }
        }
        if (hasEmptyError) ComposerErrorText()
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ComposerFormatButton(R.string.action_composer_format_bold, "B", onClick = { onApplyFormat(MarkdownFormatAction.Bold) })
            ComposerFormatButton(R.string.action_composer_format_italic, "I", onClick = { onApplyFormat(MarkdownFormatAction.Italic) })
            ComposerIconButton(
                description = stringResource(R.string.composer_add_link_description),
                icon = R.drawable.ic_link_white_24dp,
                onClick = { onInsertAttachment(ComposerAttachment.Link) },
            )
            AttachMenuButton(
                expanded = attachmentMenuExpanded,
                onExpandedChange = onAttachmentMenuExpandedChange,
                onInsertAttachment = onInsertAttachment,
            )
            MoreActionsButton(
                expanded = overflowExpanded,
                onExpandedChange = onOverflowExpandedChange,
                includeMedia = true,
                onApplyFormat = onApplyFormat,
                onInsertAttachment = onInsertAttachment,
                onPickGif = onPickGif,
                onExpand = null,
            )
            if (context.isEditing && onCancelEdit != null) {
                TextButton(
                    onClick = onCancelEdit,
                    enabled = !isSubmitting,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.Cancel))
                }
            }
            if (onSubmit != null) {
                SubmitButton(
                    isSubmitting = isSubmitting,
                    isEditing = context.isEditing,
                    isReply = context.replyTo != null || context.recipient != null,
                    compact = false,
                    onSubmit = onSubmit,
                )
            }
        }
    }
}

@Composable
private fun ComposerIdentity(
    context: ComposerContext,
    inline: Boolean,
    onCancelEdit: (() -> Unit)?,
) {
    if (!inline) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(context.heading, style = MaterialTheme.typography.titleMedium)
            context.recipient?.takeIf { it.isNotBlank() }?.let { Text(stringResource(R.string.text_message_to, it), style = MaterialTheme.typography.bodyMedium) }
            context.replyTo?.let { Text(stringResource(R.string.composer_reply_to, it), style = MaterialTheme.typography.bodyMedium) }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val identity = context.replyTo?.let { stringResource(R.string.composer_reply_to, it) }
                ?: context.recipient?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.text_message_to, it) }
            if (identity != null) {
                Text(
                    text = identity,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (context.isEditing && onCancelEdit != null) {
                TextButton(
                    onClick = onCancelEdit,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.Cancel))
                }
            }
        }
    }
}

@Composable
private fun SubmitButton(
    isSubmitting: Boolean,
    isEditing: Boolean,
    isReply: Boolean,
    compact: Boolean,
    onSubmit: () -> Unit,
) {
    if (compact && isReply) {
        val description = stringResource(
            if (isSubmitting) R.string.composer_sending_description else R.string.composer_send_description,
        )
        IconButton(
            onClick = onSubmit,
            enabled = !isSubmitting,
            modifier = Modifier.size(48.dp).semantics { contentDescription = description },
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_send_white_24dp),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    } else {
        Button(
            onClick = onSubmit,
            enabled = !isSubmitting,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.Sending))
            } else {
                Text(
                    stringResource(
                        when {
                            isEditing -> R.string.action_save
                            isReply -> R.string.action_send
                            else -> R.string.composer_post
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun ComposerFormatButton(
    descriptionRes: Int,
    symbol: String,
    onClick: () -> Unit,
) {
    val description = stringResource(descriptionRes)
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp).semantics { contentDescription = description },
    ) {
        Text(
            text = symbol,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (symbol == "B") FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ComposerIconButton(
    description: String,
    icon: Int,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp).semantics { contentDescription = description },
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AttachMenuButton(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onInsertAttachment: (ComposerAttachment) -> Unit,
) {
    Box {
        val description = stringResource(R.string.action_attach)
        IconButton(
            onClick = { onExpandedChange(true) },
            modifier = Modifier.size(48.dp).semantics { contentDescription = description },
        ) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
            AttachmentMenuItem(R.string.composer_add_image_description) {
                onExpandedChange(false)
                onInsertAttachment(ComposerAttachment.Image)
            }
            AttachmentMenuItem(R.string.composer_add_youtube_description) {
                onExpandedChange(false)
                onInsertAttachment(ComposerAttachment.Youtube)
            }
            AttachmentMenuItem(R.string.composer_add_video_description) {
                onExpandedChange(false)
                onInsertAttachment(ComposerAttachment.Webm)
            }
        }
    }
}

@Composable
private fun GifButton(onPickGif: () -> Unit) {
    ComposerIconButton(
        description = stringResource(R.string.composer_add_gif_description),
        icon = R.drawable.ic_gif_white_24dp,
        onClick = onPickGif,
    )
}

@Composable
private fun MoreActionsButton(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    includeMedia: Boolean,
    onApplyFormat: (MarkdownFormatAction) -> Unit,
    onInsertAttachment: (ComposerAttachment) -> Unit,
    onPickGif: () -> Unit,
    onExpand: (() -> Unit)?,
) {
    Box {
        ComposerIconButton(
            description = stringResource(R.string.composer_more_actions_description),
            icon = R.drawable.ic_menu_grey_600_24dp,
            onClick = { onExpandedChange(true) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
            FormatMenuItem(R.string.action_composer_format_strike, MarkdownFormatAction.Strike, onExpandedChange, onApplyFormat)
            FormatMenuItem(R.string.action_composer_format_numbered_list, MarkdownFormatAction.NumberedList, onExpandedChange, onApplyFormat)
            FormatMenuItem(R.string.action_composer_format_bullet_list, MarkdownFormatAction.BulletList, onExpandedChange, onApplyFormat)
            FormatMenuItem(R.string.action_composer_format_heading, MarkdownFormatAction.Heading, onExpandedChange, onApplyFormat)
            FormatMenuItem(R.string.action_composer_format_center, MarkdownFormatAction.Center, onExpandedChange, onApplyFormat)
            FormatMenuItem(R.string.action_composer_format_quote, MarkdownFormatAction.Quote, onExpandedChange, onApplyFormat)
            FormatMenuItem(R.string.action_composer_format_code, MarkdownFormatAction.Code, onExpandedChange, onApplyFormat)
            if (includeMedia) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.composer_add_gif_description)) },
                    onClick = {
                        onExpandedChange(false)
                        onPickGif()
                    },
                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                )
                AttachmentMenuItem(R.string.composer_add_youtube_description) {
                    onExpandedChange(false)
                    onInsertAttachment(ComposerAttachment.Youtube)
                }
                AttachmentMenuItem(R.string.composer_add_video_description) {
                    onExpandedChange(false)
                    onInsertAttachment(ComposerAttachment.Webm)
                }
            }
            onExpand?.let { expand ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.description_composer_expand)) },
                    onClick = {
                        onExpandedChange(false)
                        expand()
                    },
                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                )
            }
        }
    }
}

@Composable
private fun FormatMenuItem(
    labelRes: Int,
    action: MarkdownFormatAction,
    onExpandedChange: (Boolean) -> Unit,
    onApplyFormat: (MarkdownFormatAction) -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(labelRes)) },
        onClick = {
            onExpandedChange(false)
            onApplyFormat(action)
        },
        modifier = Modifier.sizeIn(minHeight = 48.dp),
    )
}

@Composable
private fun AttachmentMenuItem(
    labelRes: Int,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(labelRes)) },
        onClick = onClick,
        modifier = Modifier.sizeIn(minHeight = 48.dp),
    )
}

@Composable
private fun ComposerErrorText() {
    Text(
        text = stringResource(R.string.warning_empty_input),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun AttachmentDialog(
    attachment: ComposerAttachment,
    onDismiss: () -> Unit,
    onInsert: (String) -> Unit,
) {
    var value by rememberSaveable(attachment.name, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    val title = stringResource(
        when (attachment) {
            ComposerAttachment.Link -> R.string.attach_link_title
            ComposerAttachment.Image -> R.string.attach_image_title
            ComposerAttachment.Youtube -> R.string.attach_youtube_title
            ComposerAttachment.Webm -> R.string.attach_webm_title
        },
    )
    val description = stringResource(
        when (attachment) {
            ComposerAttachment.Link -> R.string.attach_link_text
            ComposerAttachment.Image -> R.string.attach_image_text
            ComposerAttachment.Youtube -> R.string.attach_youtube_text
            ComposerAttachment.Webm -> R.string.attach_webm_text
        },
    )
    var emptyError by rememberSaveable(attachment.name) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(description, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        emptyError = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.text_enter_text)) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            val markup = markdownForAttachment(attachment, value.text)
                            if (markup == null) emptyError = true else onInsert(markup)
                        },
                    ),
                    isError = emptyError,
                    minLines = 1,
                    maxLines = 4,
                )
                if (emptyError) ComposerErrorText()
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val markup = markdownForAttachment(attachment, value.text)
                    if (markup == null) emptyError = true else onInsert(markup)
                },
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.Ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Text(stringResource(R.string.Cancel))
            }
        },
    )
}
