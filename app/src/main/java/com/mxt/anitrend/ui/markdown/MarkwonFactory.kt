package com.mxt.anitrend.ui.markdown

import android.content.Context
import android.webkit.WebSettings
import android.view.View
import co.anitrend.support.markdown.center.CenterPlugin
import co.anitrend.support.markdown.core.CorePlugin
import co.anitrend.support.markdown.ephasis.EmphasisPlugin
import co.anitrend.support.markdown.heading.HeadingPlugin
import co.anitrend.support.markdown.horizontal.HorizontalLinePlugin
import co.anitrend.support.markdown.image.ImagePlugin
import co.anitrend.support.markdown.italics.ItalicsPlugin
import co.anitrend.support.markdown.mention.MentionPlugin
import co.anitrend.support.markdown.spoiler.SpoilerPlugin
import co.anitrend.support.markdown.strike.StrikeThroughPlugin
import co.anitrend.support.markdown.webm.WebMPlugin
import co.anitrend.support.markdown.youtube.YouTubePlugin
import com.bumptech.glide.Glide
import com.mxt.anitrend.base.plugin.image.GlideImagePlugin
import com.mxt.anitrend.base.plugin.image.ImageConfigurationPlugin
import com.mxt.anitrend.base.plugin.text.TextConfigurationPlugin
import com.mxt.anitrend.util.markdown.RegexUtil
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tasklist.TaskListPlugin
import io.noties.markwon.html.HtmlPlugin
import io.noties.markwon.image.glide.GlideImagesPlugin
import io.noties.markwon.linkify.LinkifyPlugin
import java.util.regex.Pattern

/**
 * Creates the production Markdown renderer with navigation owned by the rendering route.
 * Link callbacks receive every resolved Markdown link, including AniTrend spoilers and media
 * URLs. Image callbacks receive inline-image clicks that are not wrapped in a separate link.
 */
internal fun createMarkwon(
    context: Context,
    onLinkClick: (View, String) -> Unit,
    onImageClick: (View, String) -> Unit,
): Markwon = buildMarkwon(context, onLinkClick, onImageClick, loadImages = true)

/** Creates the full text renderer for previews without wiring production DI or network image loading. */
internal fun createPreviewMarkwon(context: Context): Markwon = buildMarkwon(
    context = context,
    onLinkClick = { _, _ -> },
    onImageClick = { _, _ -> },
    loadImages = false,
)

private fun buildMarkwon(
    context: Context,
    onLinkClick: (View, String) -> Unit,
    onImageClick: (View, String) -> Unit,
    loadImages: Boolean,
): Markwon {
    val builder =
        Markwon.builder(context)
            .usePlugin(HtmlPlugin.create())
            .usePlugin(CorePlugin.create())
            .usePlugin(HorizontalLinePlugin.create())
            .usePlugin(HeadingPlugin.create())
            .usePlugin(EmphasisPlugin.create())
            .usePlugin(CenterPlugin.create())
            .usePlugin(MediaMarkupPlugin)
            .usePlugin(LinkifyPlugin.create())
            .usePlugin(SpoilerPlugin.create())
            .usePlugin(MentionPlugin.create())
            .usePlugin(StrikeThroughPlugin.create())
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(TaskListPlugin.create(context))
            .usePlugin(ItalicsPlugin.create())

    if (loadImages) {
        val userAgent = WebSettings.getDefaultUserAgent(context)
        builder.usePlugin(
            GlideImagesPlugin.create(
                GlideImagePlugin.create(
                    Glide.with(context),
                    userAgent,
                ),
            ),
        )
    }

    return builder
        .usePlugin(ImageConfigurationPlugin.create(onImageClick))
        .usePlugin(TextConfigurationPlugin.create(onLinkClick))
        .build()
}

/**
 * Bounds each conversion to one media snippet. The dependency's greedy image/video
 * patterns otherwise consume adjacent snippets and even reparse generated HTML.
 */
private object MediaMarkupPlugin : AbstractMarkwonPlugin() {
    private val image = ImagePlugin.create()
    private val video = WebMPlugin.create()
    private val youtube = YouTubePlugin.create()
    private val opener = Pattern.compile(
        "(img\\s?(?:\\d+(?:px|%)?)?\\s?|webm\\d*|youtube\\d*)\\(",
        Pattern.CASE_INSENSITIVE,
    )

    override fun processMarkdown(markdown: String): String {
        val matcher = opener.matcher(markdown)
        if (!matcher.find()) return markdown
        val rendered = StringBuilder(markdown.length)
        var copiedUntil = 0
        do {
            var end = matcher.end()
            var depth = 1
            while (end < markdown.length && depth > 0) {
                when (markdown[end]) {
                    '(' -> depth++
                    ')' -> depth--
                    '\r', '\n' -> break
                }
                end++
            }
            if (depth != 0) {
                matcher.region(end, markdown.length)
                continue
            }
            rendered.append(markdown, copiedUntil, matcher.start())
            val snippet = markdown.substring(matcher.start(), end)
            rendered.append(
                when {
                    matcher.group(1).startsWith(RegexUtil.KEY_IMG, ignoreCase = true) -> image.processMarkdown(snippet)
                    matcher.group(1).startsWith(RegexUtil.KEY_WEB, ignoreCase = true) -> video.processMarkdown(snippet)
                    else -> youtube.processMarkdown(snippet)
                },
            )
            copiedUntil = end
            matcher.region(end, markdown.length)
        } while (matcher.find())
        return rendered.append(markdown, copiedUntil, markdown.length).toString()
    }
}
