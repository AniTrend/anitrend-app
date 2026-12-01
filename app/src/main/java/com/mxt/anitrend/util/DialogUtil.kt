package com.mxt.anitrend.util

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.dialog.fragmentActivity
import com.mxt.anitrend.ui.dialog.showComposeDialog
import com.mxt.anitrend.ui.markdown.MarkdownText
import io.noties.markwon.Markwon

/**
 * Created by max on 2017/09/16.
 * Creates different dialog types
 */
object DialogUtil {
    @JvmStatic
    fun createSelection(
        context: Context,
        @StringRes title: Int,
        selectedIndex: Int,
        selectableItems: Collection<String>,
        onPositive: (Int) -> Unit,
    ) {
        val activity = context.fragmentActivity()
        val labels = selectableItems.toList()
        showComposeDialog(activity) { dismiss ->
            SelectionAlertDialog(
                title = activity.getString(title),
                items = labels,
                initialSelection = selectedIndex,
                onDismissRequest = dismiss,
                onPositive = { index ->
                    dismiss()
                    onPositive(index)
                },
            )
        }
    }

    @JvmStatic
    fun createMessage(
        context: Context,
        @StringRes title: Int? = null,
        @StringRes content: Int,
        @StringRes positive: Int = R.string.Ok,
        @StringRes negative: Int? = R.string.Cancel,
        @StringRes neutral: Int? = null,
        @DrawableRes icon: Int? = R.drawable.ic_new_releases_white_24dp,
        onPositive: (() -> Unit)? = null,
        onNegative: (() -> Unit)? = null,
        onNeutral: (() -> Unit)? = null,
        onClose: (() -> Unit)? = null,
    ) {
        val activity = context.fragmentActivity()
        showComposeDialog(activity) { dismiss ->
            MessageAlertDialog(
                title = title?.let { activity.getString(it) },
                plainMessage = activity.getString(content),
                markdown = null,
                markwon = null,
                icon = icon,
                positiveLabel = positive.takeIf { it != 0 }?.let { activity.getString(it) },
                negativeLabel = negative?.let { activity.getString(it) },
                neutralLabel = neutral?.let { activity.getString(it) },
                onDismissRequest = {
                    dismiss()
                    onClose?.invoke()
                },
                onPositive = {
                    dismiss()
                    onPositive?.invoke()
                },
                onNegative = {
                    dismiss()
                    onNegative?.invoke()
                },
                onNeutral = {
                    dismiss()
                    onNeutral?.invoke()
                },
            )
        }
    }

    @JvmStatic
    fun createMessage(
        context: Context,
        title: String,
        content: String,
        markwon: Markwon,
        @StringRes positive: Int = R.string.Close,
        @StringRes negative: Int? = null,
        @StringRes neutral: Int? = null,
        @DrawableRes icon: Int? = R.drawable.ic_new_releases_white_24dp,
        onPositive: (() -> Unit)? = null,
        onNegative: (() -> Unit)? = null,
        onNeutral: (() -> Unit)? = null,
        onClose: (() -> Unit)? = null,
    ) {
        val activity = context.fragmentActivity()
        showComposeDialog(activity) { dismiss ->
            MessageAlertDialog(
                title = title,
                plainMessage = null,
                markdown = content,
                markwon = markwon,
                icon = icon,
                positiveLabel = positive.takeIf { it != 0 }?.let { activity.getString(it) },
                negativeLabel = negative?.let { activity.getString(it) },
                neutralLabel = neutral?.let { activity.getString(it) },
                onDismissRequest = {
                    dismiss()
                    onClose?.invoke()
                },
                onPositive = {
                    dismiss()
                    onPositive?.invoke()
                },
                onNegative = {
                    dismiss()
                    onNegative?.invoke()
                },
                onNeutral = {
                    dismiss()
                    onNeutral?.invoke()
                },
            )
        }
    }

    @JvmStatic
    fun createTagMessage(
        context: Context,
        title: String,
        content: String,
        isSpoiler: Boolean?,
        @StringRes positive: Int,
        @StringRes negative: Int,
        markwon: Markwon,
        onPositive: () -> Unit,
        onNegative: (() -> Unit)? = null,
        onClose: (() -> Unit)? = null,
    ) {
        val activity = context.fragmentActivity()
        showComposeDialog(activity) { dismiss ->
            MessageAlertDialog(
                title = title,
                plainMessage = null,
                markdown = content,
                markwon = markwon,
                icon = if (isSpoiler == true) R.drawable.ic_spoiler_tag else R.drawable.ic_loyalty_white_24dp,
                positiveLabel = activity.getString(positive),
                negativeLabel = activity.getString(negative),
                neutralLabel = null,
                onDismissRequest = {
                    dismiss()
                    onClose?.invoke()
                },
                onPositive = {
                    dismiss()
                    onPositive()
                },
                onNegative = {
                    dismiss()
                    onNegative?.invoke()
                },
                onNeutral = dismiss,
            )
        }
    }
}

@Composable
private fun SelectionAlertDialog(
    title: String,
    items: List<String>,
    initialSelection: Int,
    onDismissRequest: () -> Unit,
    onPositive: (Int) -> Unit,
) {
    var selectedIndex by remember(initialSelection, items) {
        mutableIntStateOf(initialSelection.takeIf { it in items.indices } ?: -1)
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = title) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                items.forEachIndexed { index, label ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedIndex = index }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedIndex == index,
                            onClick = { selectedIndex = index },
                        )
                        Text(
                            text = label,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 8.dp),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onPositive(selectedIndex) }) {
                Text(text = androidx.compose.ui.res.stringResource(R.string.Ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = androidx.compose.ui.res.stringResource(R.string.Cancel))
            }
        },
    )
}

@Composable
private fun MessageAlertDialog(
    title: String?,
    plainMessage: String?,
    markdown: String?,
    markwon: Markwon?,
    @DrawableRes icon: Int?,
    positiveLabel: String?,
    negativeLabel: String?,
    neutralLabel: String?,
    onDismissRequest: () -> Unit,
    onPositive: () -> Unit,
    onNegative: () -> Unit,
    onNeutral: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = icon?.let { iconResource ->
            {
                Icon(
                    painter = painterResource(iconResource),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
        title = title?.let { value -> { Text(text = value) } },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (markdown != null && markwon != null) {
                    MarkdownText(markdown = markdown, markwon = markwon, modifier = Modifier.fillMaxWidth())
                } else if (plainMessage != null) {
                    Text(
                        text = plainMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (negativeLabel != null) {
                    TextButton(onClick = onNegative) {
                        Text(text = negativeLabel)
                    }
                }
                if (neutralLabel != null) {
                    TextButton(onClick = onNeutral) {
                        Text(text = neutralLabel)
                    }
                }
                if (positiveLabel != null) {
                    Button(onClick = onPositive) {
                        Text(text = positiveLabel)
                    }
                }
            }
        },
    )
}
