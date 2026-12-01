package com.mxt.anitrend.view.sheet

import android.app.Dialog
import android.os.Bundle
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView

import androidx.compose.ui.res.stringResource
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.sheet.BottomSheetBase
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.dialog.ComposeSheetScaffold
import com.mxt.anitrend.ui.markdown.MarkdownText
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import io.noties.markwon.Markwon
import org.koin.android.ext.android.inject

class BottomSheetSpoiler : BottomSheetBase<Unit>() {
    private var composeView: ComposeView? = null

    private val settings by inject<Settings>()

    private val text by lazy(LazyThreadSafetyMode.NONE) {
        fromBundle(arguments)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        val sheet = ComposeView(requireContext())
        composeView = sheet
        val markwon = createRouteMarkwon(requireActivity())
        val title = mTitle.takeIf { it != 0 }?.let { getString(it) }
            ?: getString(R.string.title_bottom_sheet_spoiler)
        sheet.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                SpoilerSheet(
                    title = title,
                    text = text,
                    markwon = markwon,
                    onClose = {
                        if (bottomSheetBehavior == null || !closeDialog()) dismiss()
                    },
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

        fun setText(text: String?): BottomSheetBuilder {
            bundle.putString(KeyUtil.arg_text, text)
            return this
        }
    }

    companion object {
        fun newInstance(bundle: Bundle): BottomSheetSpoiler {
            val fragment = BottomSheetSpoiler()
            fragment.arguments = bundle
            return fragment
        }

        /**
         * Documented legacy channel: the spoiler body is rendered text, not identity.
         * It stays on arg_text (set by [Builder.setText]) until a spoiler-state model
         * is designed. Reads mirror the pre-refactor getter exactly (absent → null).
         */
        fun fromBundle(bundle: Bundle?): String? = resolveLegacyText(bundle?.getString(KeyUtil.arg_text))

        @VisibleForTesting
        internal fun resolveLegacyText(raw: String?): String? = raw
    }
}

@Composable
private fun SpoilerSheet(
    title: String,
    text: String?,
    markwon: Markwon,
    onClose: () -> Unit,
) {
    ComposeSheetScaffold(title = title, onClose = onClose) {
        if (text.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(AniTrendLayout.screenInset),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.error_unresolved_type),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(AniTrendLayout.screenInset),
            ) {
                MarkdownText(
                    markdown = text,
                    markwon = markwon,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
