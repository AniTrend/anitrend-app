package com.mxt.anitrend.util.media

import android.content.SharedPreferences
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import com.mxt.anitrend.R
import com.mxt.anitrend.base.interfaces.event.LifecycleListener
import com.mxt.anitrend.util.Settings
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber

/** Opens the identity-only media list editor for the selected media item. */
class MediaActionUtil private constructor(
    private val context: FragmentActivity,
) : LifecycleListener,
    KoinComponent {
    private val settings by inject<Settings>()
    private var mediaId: Long = 0L

    private fun setMediaId(mediaId: Long) {
        this.mediaId = mediaId
    }

    fun startSeriesAction() {
        if (!settings.isAuthenticated) {
            Toast.makeText(context, R.string.info_login_req, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            MediaDialogUtil.createSeriesManage(context, mediaId, mediaType = null)
        } catch (exception: Exception) {
            Timber.e(exception)
        }
    }

    override fun onPause(changeListener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun onResume(changeListener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun onDestroy() = Unit

    class Builder {
        private var mediaId: Long = 0

        fun setId(mediaId: Long) = apply {
            this.mediaId = mediaId
        }

        fun build(context: FragmentActivity): MediaActionUtil {
            val mediaActionUtil = MediaActionUtil(context)
            mediaActionUtil.setMediaId(mediaId)
            return mediaActionUtil
        }
    }
}
