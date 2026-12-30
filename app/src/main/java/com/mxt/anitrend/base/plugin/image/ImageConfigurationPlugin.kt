package com.mxt.anitrend.base.plugin.image

import android.view.View
import io.noties.markwon.*
import io.noties.markwon.core.CoreProps
import io.noties.markwon.core.spans.LinkSpan
import io.noties.markwon.image.ImageProps
import org.commonmark.node.Image

internal class ImageConfigurationPlugin private constructor(
    private val onImageClick: (View, String) -> Unit,
) : AbstractMarkwonPlugin() {

    override fun configureSpansFactory(builder: MarkwonSpansFactory.Builder) {
        builder.appendFactory(Image::class.java) { config: MarkwonConfiguration, props: RenderProps ->
            LinkSpan(
                config.theme(),
                ImageProps.DESTINATION.require(props),
                ImageLinkResolver(
                    CoreProps.LINK_DESTINATION.get(props),
                    config.linkResolver(),
                    onImageClick,
                ),
            )
        }
    }

    private class ImageLinkResolver(
        val linkDestination: String?,
        val original: LinkResolver,
        val onImageClick: (View, String) -> Unit,
    ) : LinkResolver {
        override fun resolve(view: View, link: String) {
            if (linkDestination.isNullOrEmpty()) {
                onImageClick(view, link)
            } else {
                original.resolve(view, linkDestination)
            }
        }
    }

    companion object {
        fun create(onImageClick: (View, String) -> Unit) = ImageConfigurationPlugin(onImageClick)
    }
}
