package com.mxt.anitrend.fixture

import android.content.Context
import android.content.res.AssetManager
import io.wax911.emojify.EmojiManager
import io.wax911.emojify.serializer.gson.GsonDeserializer
import java.io.ByteArrayInputStream
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock

/** Real parser with an empty dictionary for tests whose drafts contain ordinary text. */
internal object EmojiFixtures {
    fun managerWithoutEmojiEntries(): EmojiManager {
        val context = mock(Context::class.java)
        val assets = mock(AssetManager::class.java)
        doReturn(assets).`when`(context).assets
        doAnswer { ByteArrayInputStream("[]".toByteArray(Charsets.UTF_8)) }
            .`when`(assets).open("emoticons/emoji.json")
        return EmojiManager.create(context, GsonDeserializer())
    }
}
