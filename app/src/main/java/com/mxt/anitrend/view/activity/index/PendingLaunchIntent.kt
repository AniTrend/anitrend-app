package com.mxt.anitrend.view.activity.index

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import androidx.core.os.BundleCompat
import com.mxt.anitrend.navigation.extension.ARG_CHARACTER_SCREEN
import com.mxt.anitrend.navigation.extension.ARG_COMMENT_SCREEN
import com.mxt.anitrend.navigation.extension.ARG_MEDIA_SCREEN
import com.mxt.anitrend.navigation.extension.ARG_SETTINGS_CATEGORY_SCREEN
import com.mxt.anitrend.navigation.extension.ARG_STAFF_SCREEN
import com.mxt.anitrend.navigation.extension.ARG_STUDIO_SCREEN
import com.mxt.anitrend.navigation.extension.ARG_USER_SCREEN
import com.mxt.anitrend.navigation.model.CharacterScreenParam
import com.mxt.anitrend.navigation.model.CommentScreenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.model.SettingsCategoryScreenParam
import com.mxt.anitrend.navigation.model.StaffScreenParam
import com.mxt.anitrend.navigation.model.StudioScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam

/** A sanitized launch request carried through first-run UI without forwarding arbitrary Intent state. */
internal class PendingLaunchIntent private constructor(
    private val action: String?,
    private val data: String?,
    private val type: String?,
    private val readUriPermission: Boolean,
    private val streamUris: List<String>,
    private val extras: Bundle,
) {
    fun toExplicitIntent(context: Context, target: Class<out Activity>): Intent = Intent(context, target).apply {
        this@PendingLaunchIntent.action?.let { this.action = it }
        val uri = this@PendingLaunchIntent.data?.let(Uri::parse)
        val mimeType = this@PendingLaunchIntent.type
        when {
            uri != null && mimeType != null -> setDataAndType(uri, mimeType)
            uri != null -> setData(uri)
            mimeType != null -> setType(mimeType)
        }
        val routeExtras = this@PendingLaunchIntent.extras
        if (!routeExtras.isEmpty) putExtras(routeExtras)
        val streams = streamUris.map(Uri::parse)
        if (streams.isNotEmpty()) {
            when (action) {
                Intent.ACTION_SEND -> putExtra(Intent.EXTRA_STREAM, streams.first())
                Intent.ACTION_SEND_MULTIPLE -> putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(streams))
            }
        }
        attachContentTransfer(this, streams, uri)
    }

    fun toEnvelopeIntent(context: Context, target: Class<out Activity>): Intent {
        val streams = streamUris.map(Uri::parse)
        val dataUri = data?.let(Uri::parse)
        return Intent(context, target)
            .putExtra(EXTRA_PENDING_LAUNCH, toBundle())
            .also { attachContentTransfer(it, streams, dataUri) }
    }

    private fun attachContentTransfer(intent: Intent, streamUris: List<Uri>, dataUri: Uri?) {
        val contentData = dataUri?.takeIf { it.scheme == "content" }
        val grantedUris = if (contentData == null || contentData in streamUris) streamUris else streamUris + contentData
        grantedUris.firstOrNull()?.let { first ->
            val clip = ClipData.newRawUri("Shared content", first)
            for (index in 1 until grantedUris.size) {
                clip.addItem(ClipData.Item(grantedUris[index]))
            }
            intent.clipData = clip
        }
        if (readUriPermission) intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun toBundle(): Bundle = Bundle().apply {
        putString(KEY_ACTION, action)
        putString(KEY_DATA, data)
        putString(KEY_TYPE, type)
        putBoolean(KEY_READ_URI_PERMISSION, readUriPermission)
        putStringArrayList(KEY_STREAM_URIS, ArrayList(streamUris))
        putBundle(KEY_EXTRAS, Bundle(extras))
    }

    companion object {
        private const val EXTRA_PENDING_LAUNCH = "com.mxt.anitrend.internal.pending_launch"
        private const val KEY_ACTION = "action"
        private const val KEY_DATA = "data"
        private const val KEY_TYPE = "type"
        private const val KEY_READ_URI_PERMISSION = "read_uri_permission"
        private const val KEY_STREAM_URIS = "stream_uris"
        private const val KEY_EXTRAS = "route_extras"

        private val safeActions = setOf(
            Intent.ACTION_MAIN,
            Intent.ACTION_SEARCH,
            Intent.ACTION_SEND,
            Intent.ACTION_SEND_MULTIPLE,
            Intent.ACTION_VIEW,
        )

        fun fromIntent(intent: Intent): PendingLaunchIntent {
            val sourceExtras = intent.extras
            sourceExtras?.classLoader = PendingLaunchIntent::class.java.classLoader
            if (sourceExtras?.containsKey(EXTRA_PENDING_LAUNCH) == true) {
                val envelope = runCatching { sourceExtras.getBundle(EXTRA_PENDING_LAUNCH) }.getOrNull()
                    ?: return empty()
                return fromBundle(envelope)
            }
            val action = intent.action?.takeIf(safeActions::contains)
            return PendingLaunchIntent(
                action = action,
                data = intent.dataString,
                type = intent.type,
                readUriPermission = intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0,
                streamUris = readStreamUris(intent, sourceExtras, action),
                extras = copyRouteExtras(sourceExtras),
            )
        }

        fun fromBundle(bundle: Bundle): PendingLaunchIntent {
            bundle.classLoader = PendingLaunchIntent::class.java.classLoader
            val action = readString(bundle, KEY_ACTION)?.takeIf(safeActions::contains)
            val extras = runCatching { bundle.getBundle(KEY_EXTRAS) }.getOrNull().also {
                it?.classLoader = PendingLaunchIntent::class.java.classLoader
            }
            val safeStreamUris = runCatching { bundle.getStringArrayList(KEY_STREAM_URIS).orEmpty() }
                .getOrDefault(arrayListOf())
                .mapNotNull(::safeUriString)
            return PendingLaunchIntent(
                action = action,
                data = readString(bundle, KEY_DATA),
                type = readString(bundle, KEY_TYPE),
                readUriPermission = readBoolean(bundle, KEY_READ_URI_PERMISSION),
                streamUris = if (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE) safeStreamUris else emptyList(),
                extras = copyRouteExtras(extras),
            )
        }

        private fun empty() = PendingLaunchIntent(
            action = null,
            data = null,
            type = null,
            readUriPermission = false,
            streamUris = emptyList(),
            extras = Bundle(),
        )

        private fun copyRouteExtras(source: Bundle?): Bundle {
            if (source == null) return Bundle()
            val scalarSource = Bundle(source).apply { classLoader = PendingLaunchIntent::class.java.classLoader }
            val result = Bundle()
            scalarSource.keySet().forEach { key ->
                val value = runCatching { scalarSource.get(key) }.getOrNull() ?: return@forEach
                when (value) {
                    is String -> result.putString(key, value)
                    is CharSequence -> result.putString(key, value.toString())
                    is Boolean -> result.putBoolean(key, value)
                    is Byte -> result.putByte(key, value)
                    is Char -> result.putChar(key, value)
                    is Short -> result.putShort(key, value)
                    is Int -> result.putInt(key, value)
                    is Long -> result.putLong(key, value)
                    is Float -> result.putFloat(key, value)
                    is Double -> result.putDouble(key, value)
                    is ByteArray -> result.putByteArray(key, value)
                    is CharArray -> result.putCharArray(key, value)
                    is ShortArray -> result.putShortArray(key, value)
                    is IntArray -> result.putIntArray(key, value)
                    is LongArray -> result.putLongArray(key, value)
                    is FloatArray -> result.putFloatArray(key, value)
                    is DoubleArray -> result.putDoubleArray(key, value)
                    is BooleanArray -> result.putBooleanArray(key, value)
                    is Array<*> -> if (value.all { it is String }) {
                        result.putStringArray(key, value.map { it as String }.toTypedArray())
                    }
                    is ArrayList<*> -> if (value.all { it is String }) {
                        result.putStringArrayList(key, ArrayList(value.map { it as String }))
                    }
                }
            }
            source.classLoader = PendingLaunchIntent::class.java.classLoader
            copyScreenParam<MediaScreenParam>(source, result, ARG_MEDIA_SCREEN)
            copyScreenParam<CommentScreenParam>(source, result, ARG_COMMENT_SCREEN)
            copyScreenParam<StudioScreenParam>(source, result, ARG_STUDIO_SCREEN)
            copyScreenParam<CharacterScreenParam>(source, result, ARG_CHARACTER_SCREEN)
            copyScreenParam<StaffScreenParam>(source, result, ARG_STAFF_SCREEN)
            copyScreenParam<UserScreenParam>(source, result, ARG_USER_SCREEN)
            copyScreenParam<SettingsCategoryScreenParam>(source, result, ARG_SETTINGS_CATEGORY_SCREEN)
            return result
        }

        private inline fun <reified T : Parcelable> copyScreenParam(source: Bundle, target: Bundle, key: String) {
            runCatching { BundleCompat.getParcelable(source, key, T::class.java) }
                .getOrNull()
                ?.let { target.putParcelable(key, it) }
        }

        private fun readStreamUris(intent: Intent, source: Bundle?, action: String?): List<String> {
            if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return emptyList()
            val uris = ArrayList<Uri>()
            if (source != null) {
                val streamSource = Bundle(source).apply { classLoader = PendingLaunchIntent::class.java.classLoader }
                val value = runCatching { streamSource.get(Intent.EXTRA_STREAM) }.getOrNull()
                when (value) {
                    is Uri -> uris.add(value)
                    is ArrayList<*> -> value.forEach { item ->
                        if (item is Uri && item !in uris) uris.add(item)
                    }
                }
            }
            intent.clipData?.let { clipData ->
                for (index in 0 until clipData.itemCount) {
                    clipData.getItemAt(index).uri?.let { uri ->
                        if (uri !in uris) uris.add(uri)
                    }
                }
            }
            return uris.map(Uri::toString)
        }

        private fun readString(source: Bundle, key: String): String? = runCatching { source.getString(key) }.getOrNull()

        private fun readBoolean(source: Bundle, key: String): Boolean = runCatching { source.getBoolean(key) }.getOrDefault(false)

        private fun safeUriString(value: String): String? = runCatching { Uri.parse(value).takeIf { it.scheme != null }?.toString() }.getOrNull()
    }
}
