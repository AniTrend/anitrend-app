package com.mxt.anitrend.util.markdown

import android.content.Context
import android.webkit.MimeTypeMap
import android.view.View
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.markdown.createMarkwon
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.view.activity.base.VideoPlayerActivity
import com.mxt.anitrend.view.sheet.BottomSheetSpoiler
import io.noties.markwon.Markwon
import io.noties.markwon.LinkResolverDef

private val VIDEO_EXTENSION = Regex("mp4|webm", RegexOption.IGNORE_CASE)

/** Creates a route-owned renderer with the existing application link and image destinations. */
internal fun createRouteMarkwon(context: Context): Markwon {
    val externalLinks = LinkResolverDef()
    return createMarkwon(
        context = context,
        onLinkClick = { view, link ->
            when {
                link.startsWith("app.anitrend") -> {
                    (context as? FragmentActivity)?.let { activity ->
                        val spoiler =
                            BottomSheetSpoiler.Builder()
                                .setText(link.toUri().getQueryParameter("data"))
                                .setTitle(R.string.title_bottom_sheet_spoiler)
                                .build()
                        spoiler.show(activity.supportFragmentManager, spoiler.tag)
                    }
                }
                MimeTypeMap.getFileExtensionFromUrl(link).matches(VIDEO_EXTENSION) ->
                    context.startActivity(VideoPlayerActivity.newIntent(context, link))
                else -> externalLinks.resolve(view, link)
            }
        },
        onImageClick = { view: View, imageUrl: String -> CompatUtil.imagePreview(view, imageUrl) },
    )
}
