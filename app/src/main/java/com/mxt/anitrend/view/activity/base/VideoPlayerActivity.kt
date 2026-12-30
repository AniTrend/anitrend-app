package com.mxt.anitrend.view.activity.base

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player as Media3PlayerContract
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.material3.Player as Media3Player
import androidx.media3.ui.compose.material3.PlayerDefaults
import androidx.media3.ui.compose.material3.R as Media3Material3R
import androidx.media3.ui.compose.material3.buttons.SeekBackButton
import androidx.media3.ui.compose.material3.buttons.SeekForwardButton
import com.mxt.anitrend.R
import com.mxt.anitrend.navigation.extension.putScreenParam
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.VideoPlayerScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.view.activity.CommonActivity
import timber.log.Timber

class VideoPlayerActivity : CommonActivity() {

    companion object {
        fun newIntent(context: Context, param: VideoPlayerScreenParam): Intent = Intent(context, VideoPlayerActivity::class.java).apply {
            putScreenParam(param)
            // Interim boundary: keep the legacy wire key alongside the typed param
            // until all pre-bridge callers and fixtures migrate.
            putExtra(KeyUtil.arg_model, param.url)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

        /**
         * Compatibility overload preserving the legacy URL-based callers. Bridges
         * into the typed parameter so navigation always uses [VideoPlayerScreenParam].
         */
        fun newIntent(context: Context, contentLink: String): Intent = newIntent(context, VideoPlayerScreenParam(url = contentLink))

        /**
         * Resolves the typed parameter from the intent.
         *
         * The typed parameter is read first. Pre-bridge callers still write the
         * legacy [KeyUtil.arg_model] extra, so that value is bridged here via
         * [resolve]. The bridge is a scalar conversion point inside the activity,
         * not a parcel path for any remote model.
         */
        fun fromIntent(intent: Intent): VideoPlayerScreenParam? = resolve(
            typed = intent.screenParam<VideoPlayerScreenParam>(),
            legacyUrl = intent.getStringExtra(KeyUtil.arg_model),
        )

        /**
         * Production parsing rule for the video player destination.
         *
         * A present typed parameter wins; it is accepted only when it carries a
         * non-empty url. Otherwise the legacy [KeyUtil.arg_model] extra is bridged
         * via [parseUrl]. Blank strings remain valid, preserving the pre-refactor
         * `isNullOrEmpty` contract.
         */
        @VisibleForTesting
        internal fun resolve(typed: VideoPlayerScreenParam?, legacyUrl: String?): VideoPlayerScreenParam? {
            typed?.let { param ->
                return if (param.url.isNotEmpty()) param else null
            }
            return parseUrl(legacyUrl)
        }

        @VisibleForTesting
        internal fun parseUrl(raw: String?): VideoPlayerScreenParam? = if (!raw.isNullOrEmpty()) VideoPlayerScreenParam(url = raw) else null
    }

    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val args = fromIntent(intent)
        if (args != null) {
            startPlayer(args.url)
        } else {
            Toast.makeText(this, R.string.text_error_request, Toast.LENGTH_LONG).show()
        }

        setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                VideoPlayerContent(player)
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun startPlayer(link: String) {
        player = ExoPlayer.Builder(this).build().also { exoPlayer ->
            exoPlayer.setMediaItem(MediaItem.fromUri(link))
            exoPlayer.prepare()

            exoPlayer.addListener(object : Media3PlayerContract.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    Timber.e(error, "Video playback error")
                    Toast.makeText(this@VideoPlayerActivity, R.string.text_error_request, Toast.LENGTH_LONG).show()
                    finish()
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Media3PlayerContract.STATE_ENDED) {
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            })
        }
    }

    override fun onStart() {
        super.onStart()
        player?.playWhenReady = true
    }

    override fun onStop() {
        super.onStop()
        player?.playWhenReady = false
    }

    override fun onDestroy() {
        super.onDestroy()
        player?.release()
        player = null
    }
}

@OptIn(ExperimentalApi::class, UnstableApi::class)
@Composable
internal fun VideoPlayerContent(player: ExoPlayer?) {
    val seekButtonModifier = Modifier
        .size(50.dp)
        .background(
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
            ButtonDefaults.shape,
        )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        player?.let { currentPlayer ->
            Media3Player(
                player = currentPlayer,
                modifier = Modifier.fillMaxSize(),
                showControls = true,
                centerControls = { mediaPlayer, showControls ->
                    PlayerDefaults.CenterControls(
                        player = mediaPlayer,
                        visible = showControls,
                        modifier = Modifier.fillMaxWidth(),
                        back = { seekPlayer ->
                            SeekBackButton(
                                player = seekPlayer,
                                modifier = seekButtonModifier,
                                contentDescription = {
                                    val seconds = (seekBackAmountMs / 1_000).toInt()
                                    pluralStringResource(
                                        Media3Material3R.plurals.seek_back_by_amount_button,
                                        seconds,
                                        seconds,
                                    )
                                },
                            )
                        },
                        forward = { seekPlayer ->
                            SeekForwardButton(
                                player = seekPlayer,
                                modifier = seekButtonModifier,
                                contentDescription = {
                                    val seconds = (seekForwardAmountMs / 1_000).toInt()
                                    pluralStringResource(
                                        Media3Material3R.plurals.seek_forward_by_amount_button,
                                        seconds,
                                        seconds,
                                    )
                                },
                            )
                        },
                    )
                },
                bottomControls = { mediaPlayer, showControls ->
                    PlayerDefaults.BottomControls(
                        player = mediaPlayer,
                        visible = showControls,
                        modifier = Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                            ),
                        ),
                    )
                },
            )
        }
    }
}
