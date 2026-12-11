package com.mxt.anitrend.base.plugin.text

import android.view.View
import io.noties.markwon.*

internal class TextConfigurationPlugin private constructor(
    private val onLinkClick: (View, String) -> Unit,
) : AbstractMarkwonPlugin() {

    override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
        builder.linkResolver(object : LinkResolverDef() {
            override fun resolve(view: View, link: String) {
                onLinkClick(view, link)
            }
        })
    }

    companion object {
        fun create(onLinkClick: (View, String) -> Unit) = TextConfigurationPlugin(onLinkClick)
    }
}
