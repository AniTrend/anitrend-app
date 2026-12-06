package com.mxt.anitrend.view.sheet

import android.app.Dialog
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.sheet.BottomSheetBase
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.dialog.ComposeSheetScaffold
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.ui.markdown.MarkdownText
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import io.noties.markwon.Markwon
import org.koin.android.ext.android.inject

/** Displays a Markdown message with optional positive and negative actions. */
class BottomSheetMessage : BottomSheetBase<Unit>() {
    private var composeView: ComposeView? = null

    private val settings by inject<Settings>()

    companion object {
        @JvmStatic
        fun newInstance(bundle: Bundle): BottomSheetMessage = BottomSheetMessage().apply {
            arguments = bundle
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        val sheet = ComposeView(requireContext())
        composeView = sheet
        val markwon = createRouteMarkwon(requireActivity())
        val title = mTitle.takeIf { it != 0 }?.let { getString(it) }
        val message = mText.takeIf { it != 0 }?.let { getString(it) }
        val close: () -> Unit = {
            if (bottomSheetBehavior == null || !closeDialog()) dismiss()
        }
        sheet.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                MessageSheet(
                    title = title,
                    message = message,
                    markwon = markwon,
                    positive = mPositive,
                    negative = mNegative,
                    onPositive = {
                        bottomSheetChoice?.onPositiveButton()
                        close()
                    },
                    onNegative = {
                        bottomSheetChoice?.onNegativeButton()
                        close()
                    },
                    onClose = close,
                )
            }
        }
        dialog.setContentView(sheet)
        createBottomSheetBehavior(sheet)
        return dialog
    }

    override fun onDestroyView() {
        composeView?.disposeComposition()
        composeView = null
        super.onDestroyView()
    }

    class Builder : BottomSheetBuilder() {
        override fun build(): BottomSheetBase<*> = newInstance(bundle)

        fun setText(
            @StringRes text: Int,
        ): Builder {
            bundle.putInt(com.mxt.anitrend.util.KeyUtil.arg_text, text)
            return this
        }
    }
}

@Composable
private fun MessageSheet(
    title: String?,
    message: String?,
    markwon: Markwon,
    positive: Int,
    negative: Int,
    onPositive: () -> Unit,
    onNegative: () -> Unit,
    onClose: () -> Unit,
) {
    ComposeSheetScaffold(
        title = title,
        onClose = onClose,
        footer = {
            if (negative != 0 || positive != 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AniTrendLayout.screenInset, vertical = AniTrendLayout.compactSpacing),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (negative != 0) {
                        TextButton(onClick = onNegative) {
                            Text(stringResource(negative))
                        }
                    }
                    if (positive != 0) {
                        Button(
                            onClick = onPositive,
                            modifier = Modifier.padding(start = AniTrendLayout.compactSpacing),
                        ) {
                            Text(stringResource(positive))
                        }
                    }
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(AniTrendLayout.screenInset),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                AniTrendImage(
                    model = R.mipmap.ic_launcher_round,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    crossfadeDurationMillis = 0,
                    errorResource = null,
                )
                Spacer(modifier = Modifier.width(AniTrendLayout.relatedSpacing))
                MarkdownText(
                    markdown = message?.takeIf(String::isNotBlank)
                        ?: stringResource(R.string.error_unresolved_type),
                    markwon = markwon,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
