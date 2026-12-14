package com.mxt.anitrend.view.sheet

import android.app.Dialog
import android.os.Bundle
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.sheet.BottomSheetBase
import com.mxt.anitrend.data.store.review.ReviewStore
import com.mxt.anitrend.domain.model.ReviewRecord
import com.mxt.anitrend.extension.parcelable
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.extension.screenParamKey
import com.mxt.anitrend.navigation.model.ReviewScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.dialog.ComposeSheetScaffold
import com.mxt.anitrend.ui.image.AniTrendAvatarImage
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.ui.markdown.MarkdownText
import com.mxt.anitrend.ui.media.RatingStars
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.date.DateUtil
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import io.noties.markwon.Markwon
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * Created by max on 2017/11/05.
 * Review reader bottom sheet
 *
 * Renders the canonical [ReviewRecord] observed from [ReviewStore]. Navigation is
 * identity-only: the bundle carries [ReviewScreenParam] (review, media, and user ids)
 * rather than a complete review entity.
 */
class BottomReviewReader : BottomSheetBase<ReviewRecord>() {
    private var model by mutableStateOf<ReviewRecord?>(null)
    private var reviewParam: ReviewScreenParam? = null
    private var composeView: ComposeView? = null
    private var authorResultSent = false

    private val reviewStore by inject<ReviewStore>()

    companion object {
        const val AUTHOR_RESULT_KEY = "review_reader_author"
        const val AUTHOR_ID_KEY = "review_reader_author_id"
        const val TAG = "review_reader"

        /** Creates a review reader sheet with the supplied arguments. */
        @JvmStatic
        fun newInstance(bundle: Bundle): BottomReviewReader = BottomReviewReader().apply {
            arguments = bundle
        }

        /**
         * Resolves the review identity from the sheet arguments.
         *
         * The typed [ReviewScreenParam] under the stable ARG_REVIEW_SCREEN key wins
         * when present; otherwise the legacy arg_model channel (pre-migration
         * builders) is bridged.
         */
        fun fromBundle(bundle: Bundle?): ReviewScreenParam? = resolve(
            typed = bundle?.screenParam<ReviewScreenParam>(),
            legacy = bundle?.parcelable(KeyUtil.arg_model),
        )

        @VisibleForTesting
        internal fun resolve(typed: ReviewScreenParam?, legacy: ReviewScreenParam?): ReviewScreenParam? {
            typed?.let { return it }
            return legacy
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reviewParam = fromBundle(arguments)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val reviewId = reviewParam?.reviewId ?: return@repeatOnLifecycle
                reviewStore.observeReview(reviewId).collect { model = it }
            }
        }
    }
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        val sheet = ComposeView(requireContext())
        composeView = sheet
        val markwon = createRouteMarkwon(requireActivity())
        sheet.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                ReviewReaderSheet(
                    title = mTitle.takeIf { it != 0 }?.let { getString(it) },
                    review = model,
                    markwon = markwon,
                    onClose = {
                        if (bottomSheetBehavior == null || !closeDialog()) dismiss()
                    },
                    onUserClick = ::openAuthor,
                )
            }
        }
        dialog.setContentView(sheet)
        createBottomSheetBehavior(sheet)
        return dialog
    }

    private fun openAuthor() {
        val userId = model?.user?.id ?: reviewParam?.userId ?: return
        if (authorResultSent) return
        authorResultSent = true
        parentFragmentManager.setFragmentResult(
            AUTHOR_RESULT_KEY,
            Bundle().apply { putLong(AUTHOR_ID_KEY, userId) },
        )
        dismiss()
    }

    override fun onDestroyView() {
        model = null
        composeView?.disposeComposition()
        composeView = null
        super.onDestroyView()
    }

    /** Builds a review reader sheet from an immutable review record. */
    class Builder : BottomSheetBuilder() {
        override fun build(): BottomSheetBase<*> = newInstance(bundle)

        /** Sets the review used to resolve the canonical reader content and identity arguments. */
        fun setReview(review: ReviewRecord): Builder {
            val param = review.toReviewScreenParam()
            // Stable-key write at the production entry point; the legacy arg_model
            // channel is retained for pre-migration readers.
            bundle.putParcelable(screenParamKey<ReviewScreenParam>(), param)
            bundle.putParcelable(KeyUtil.arg_model, param)
            return this
        }
    }
}

@Composable
private fun ReviewReaderSheet(
    title: String?,
    review: ReviewRecord?,
    markwon: Markwon,
    onClose: () -> Unit,
    onUserClick: () -> Unit,
) {
    ComposeSheetScaffold(title = title, onClose = onClose) {
        if (review == null) {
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
            return@ComposeSheetScaffold
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(AniTrendLayout.screenInset),
            verticalArrangement = Arrangement.spacedBy(AniTrendLayout.sectionSpacing),
        ) {
            val userName = review.user?.name.orEmpty()
            val profileDescription = if (userName.isNotBlank()) {
                stringResource(R.string.description_review_open_profile, userName)
            } else {
                stringResource(R.string.profile_avatar_description)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(AniTrendLayout.touchTarget)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onUserClick)
                        .semantics(mergeDescendants = true) {
                            contentDescription = profileDescription
                            role = Role.Button
                        },
                ) {
                    AniTrendAvatarImage(
                        imageUrl = review.user?.avatar,
                        contentDescription = null,
                        modifier = Modifier.size(AniTrendLayout.touchTarget),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = AniTrendLayout.relatedSpacing),
                ) {
                    if (userName.isNotBlank()) {
                        Text(
                            text = userName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = DateUtil.convertDate(review.createdAt).orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
                ) {
                    review.media?.titleUserPreferred?.takeIf(String::isNotBlank)?.let { title ->
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    review.summary?.takeIf(String::isNotBlank)?.let { summary ->
                        MarkdownText(
                            markdown = "<i>$summary</i>",
                            markwon = markwon,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    RatingStars(score = review.score)
                }

                review.media?.coverImage?.takeIf(String::isNotBlank)?.let { coverImage ->
                    Spacer(modifier = Modifier.width(AniTrendLayout.relatedSpacing))
                    AniTrendImage(
                        model = coverImage,
                        contentDescription = review.media?.titleUserPreferred,
                        modifier = Modifier
                            .width(88.dp)
                            .aspectRatio(1f / KeyUtil.AspectRatio)
                            .clip(MaterialTheme.shapes.medium),
                    )
                }
            }

            review.body?.takeIf(String::isNotBlank)?.let { body ->
                MarkdownText(
                    markdown = body,
                    markwon = markwon,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Production writer mapping for the review reader sheet: extracts only the stable
 * review, media, and user identities from a [ReviewRecord]. The entity itself is
 * never parceled into the sheet bundle.
 */
@VisibleForTesting
internal fun ReviewRecord.toReviewScreenParam(): ReviewScreenParam = ReviewScreenParam(
    reviewId = id,
    mediaId = media?.id,
    mediaType = media?.type,
    userId = user?.id,
)
