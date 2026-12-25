package com.mxt.anitrend.base.custom.view.text

import android.content.Context
import android.text.util.Linkify
import android.util.AttributeSet
import android.widget.TextView
import com.mxt.anitrend.base.interfaces.view.CustomView
import io.noties.markwon.Markwon
import io.noties.markwon.image.AsyncDrawableScheduler
import me.saket.bettermovementmethod.BetterLinkMovementMethod
class RichMarkdownTextView
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : TextView(context, attrs, defStyleAttr),
    CustomView {
    private var renderedMarkdown: String? = null
    private var renderedMarkwon: Markwon? = null
    private var hasRenderedMarkdown = false

    init {
        onInit()
    }

    /**
     * Optionally included when constructing custom views
     */
    override fun onInit() {
        setTextIsSelectable(true)
        Linkify.addLinks(this, Linkify.WEB_URLS)
        movementMethod = BetterLinkMovementMethod.getInstance()
    }

    /**
     * Cancels asynchronous drawable work and releases the current Markdown body and listeners.
     */
    override fun onViewRecycled() {
        AsyncDrawableScheduler.unschedule(this)
        setOnClickListener(null)
        setOnLongClickListener(null)
        text = null
        renderedMarkdown = null
        renderedMarkwon = null
        hasRenderedMarkdown = false
    }

    fun setMarkDownText(markDownText: String?, markwon: Markwon) {
        if (hasRenderedMarkdown && renderedMarkdown == markDownText && renderedMarkwon === markwon) {
            return
        }

        AsyncDrawableScheduler.unschedule(this)
        markwon.setMarkdown(this, markDownText.orEmpty())
        renderedMarkdown = markDownText
        renderedMarkwon = markwon
        hasRenderedMarkdown = true
    }
}
