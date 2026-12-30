package com.mxt.anitrend.util.media

import android.content.Context
import androidx.fragment.app.FragmentActivity
import com.mxt.anitrend.view.sheet.BottomSheetSeriesManage
import timber.log.Timber

/**
 * Utility for showing the M3 media list management bottom sheet.
 */
internal object MediaDialogUtil {
    private val tagName = MediaDialogUtil::class.java.simpleName
    private const val TAG_MANAGE_SHEET = "media_manage_sheet"

    /**
     * Shows the BottomSheetSeriesManage dialog for the given media entry.
     *
     * @param context must be a FragmentActivity derivative
     * @param mediaId AniList media ID resolved again by the manage feature owner
     * @param mediaType wire media type used for repository resolution
     */
    @JvmStatic
    fun createSeriesManage(
        context: Context,
        mediaId: Long,
        mediaType: String?,
    ) {
        val activity = context as? FragmentActivity ?: run {
            Timber.tag(tagName).e("Cannot show BottomSheetSeriesManage: context is not a FragmentActivity")
            return
        }
        val sheet = BottomSheetSeriesManage.newInstance(mediaId, mediaType)
        sheet.show(activity.supportFragmentManager, TAG_MANAGE_SHEET)
    }
}
