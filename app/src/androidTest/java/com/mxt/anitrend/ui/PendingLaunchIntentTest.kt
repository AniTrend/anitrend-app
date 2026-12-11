package com.mxt.anitrend.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Parcel
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.extension.putScreenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.activity.base.WelcomeActivity
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.activity.index.PendingLaunchIntent
import com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PendingLaunchIntentTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun firstRunEnvelopeRetainsRouteScalarsAndDoesNotForwardArbitraryIntentExtras() {
        val uri = Uri.parse("https://anilist.co/anime/71")
        val nested = Intent(Intent.ACTION_VIEW, Uri.parse("https://attacker.invalid"))
        val original = Intent(Intent.ACTION_VIEW, uri)
            .setClass(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_MEDIA_BROWSE)
            .putExtra(KeyUtil.arg_mediaType, KeyUtil.ANIME)
            .putExtra(KeyUtil.arg_seasonYear, 2026)
            .putExtra(KeyUtil.arg_genres, arrayListOf("Action", "Drama"))
            .putExtra(KeyUtil.arg_redirect, 1234)
            .putExtra(SettingsCategoryRegistry.ARG_CATEGORY_ID, SettingsCategoryRegistry.PRIVACY)
            .putExtra("custom_scalar_route_field", "preserved")
            .putExtra("custom_boolean_route_field", true)
            .putScreenParam(MediaScreenParam(71L, KeyUtil.ANIME))
            .putExtra(Intent.EXTRA_INTENT, nested)

        val welcome = PendingLaunchIntent.fromIntent(original)
            .toEnvelopeIntent(context, WelcomeActivity::class.java)
        assertEquals(WelcomeActivity::class.java.name, welcome.component?.className)
        assertNull(welcome.action)
        assertNull(welcome.data)
        assertFalse(welcome.hasExtra(Intent.EXTRA_INTENT))

        val restored = PendingLaunchIntent.fromIntent(welcome)
            .toExplicitIntent(context, MainActivity::class.java)

        assertEquals(MainActivity::class.java.name, restored.component?.className)
        assertEquals(Intent.ACTION_VIEW, restored.action)
        assertEquals(uri, restored.data)
        assertEquals(MainActivity.ROUTE_MEDIA_BROWSE, restored.getStringExtra(MainActivity.EXTRA_ROUTE))
        assertEquals(KeyUtil.ANIME, restored.getStringExtra(KeyUtil.arg_mediaType))
        assertEquals(2026, restored.getIntExtra(KeyUtil.arg_seasonYear, 0))
        assertEquals(arrayListOf("Action", "Drama"), restored.getStringArrayListExtra(KeyUtil.arg_genres))
        assertEquals(1234, restored.getIntExtra(KeyUtil.arg_redirect, 0))
        assertEquals(SettingsCategoryRegistry.PRIVACY, restored.getStringExtra(SettingsCategoryRegistry.ARG_CATEGORY_ID))
        assertEquals("preserved", restored.getStringExtra("custom_scalar_route_field"))
        assertTrue(restored.getBooleanExtra("custom_boolean_route_field", false))
        assertEquals(MediaScreenParam(71L, KeyUtil.ANIME), restored.extras?.screenParam<MediaScreenParam>())
        assertFalse(restored.hasExtra(Intent.EXTRA_INTENT))
        assertEquals(0, restored.flags and (Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }

    @Test
    fun typedRouteSurvivesAParcelledLaunchAndRecreatedWelcomeEnvelope() {
        val original = Intent(Intent.ACTION_VIEW, Uri.parse("https://anilist.co/anime/71"))
            .putScreenParam(MediaScreenParam(71L, KeyUtil.ANIME))
            .putExtra("scalar", "preserved")
        val launchParcel = Parcel.obtain()
        val envelopeParcel = Parcel.obtain()
        try {
            original.writeToParcel(launchParcel, 0)
            launchParcel.setDataPosition(0)
            val launch = Intent.CREATOR.createFromParcel(launchParcel)
            val welcome = PendingLaunchIntent.fromIntent(launch).toEnvelopeIntent(context, WelcomeActivity::class.java)
            welcome.writeToParcel(envelopeParcel, 0)
            envelopeParcel.setDataPosition(0)
            val recreated = Intent.CREATOR.createFromParcel(envelopeParcel)
            val restored = PendingLaunchIntent.fromIntent(recreated).toExplicitIntent(context, MainActivity::class.java)
            assertEquals(MediaScreenParam(71L, KeyUtil.ANIME), restored.extras?.screenParam<MediaScreenParam>())
            assertEquals("preserved", restored.getStringExtra("scalar"))
            assertEquals(original.data, restored.data)
        } finally {
            launchParcel.recycle()
            envelopeParcel.recycle()
        }
    }

    @Test
    fun sharedTextAndGrantedUriSurviveTheFirstRunEnvelope() {
        val stream = Uri.parse("content://example.provider/shared/71")
        val original = Intent(Intent.ACTION_SEND)
            .setClass(context, MainActivity::class.java)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "https://anilist.co/anime/71")
            .putExtra(Intent.EXTRA_STREAM, stream)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .also { it.clipData = ClipData.newRawUri("Shared item", stream) }

        val welcome = PendingLaunchIntent.fromIntent(original)
            .toEnvelopeIntent(context, WelcomeActivity::class.java)
        val restored = PendingLaunchIntent.fromIntent(welcome)
            .toExplicitIntent(context, MainActivity::class.java)

        assertEquals(Intent.ACTION_SEND, restored.action)
        assertEquals("text/plain", restored.type)
        assertEquals("https://anilist.co/anime/71", restored.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals(
            stream,
            IntentCompat.getParcelableExtra(restored, Intent.EXTRA_STREAM, Uri::class.java),
        )
        assertEquals(stream, restored.clipData?.getItemAt(0)?.uri)
        assertEquals(1, restored.clipData?.itemCount)
        assertTrue(restored.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, restored.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }

    @Test
    fun sharedClipDataUriSurvivesWhenTheSenderOmitsStreamExtra() {
        val stream = Uri.parse("content://example.provider/shared/clip")
        val original = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .also { it.clipData = ClipData.newRawUri("Shared item", stream) }

        val restored = PendingLaunchIntent.fromIntent(original)
            .toEnvelopeIntent(context, WelcomeActivity::class.java)
            .let(PendingLaunchIntent::fromIntent)
            .toExplicitIntent(context, MainActivity::class.java)

        assertEquals(stream, restored.clipData?.getItemAt(0)?.uri)
        assertEquals(stream, IntentCompat.getParcelableExtra(restored, Intent.EXTRA_STREAM, Uri::class.java))
        assertTrue(restored.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}
