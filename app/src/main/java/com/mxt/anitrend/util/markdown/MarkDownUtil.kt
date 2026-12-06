package com.mxt.anitrend.util.markdown

/** Markup conversion helpers. */
object MarkDownUtil {
    fun convertLink(text: String) = RegexUtil.createLinkStandard(text)

    fun convertImage(text: String) = RegexUtil.createImageStandard(text)

    fun convertYoutube(text: String) = RegexUtil.createYoutubeStandard(text)

    fun convertVideo(text: String) = RegexUtil.createWebMStandard(text)
}
