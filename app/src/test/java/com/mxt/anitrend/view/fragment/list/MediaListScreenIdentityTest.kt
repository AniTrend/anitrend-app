package com.mxt.anitrend.view.fragment.list

import com.mxt.anitrend.util.KeyUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MediaListScreenIdentityTest {
    @Test
    fun `status options contain All and each supported list status`() {
        assertEquals(
            listOf<String?>(null) + KeyUtil.MediaListStatusValues.toList(),
            mediaListStatusFilterOptions,
        )
    }

    @Test
    fun `saved list state is scoped by owner media type and route origin`() {
        val rootAnime = MediaListScreenIdentity(
            userId = 42L,
            userName = null,
            mediaType = KeyUtil.ANIME,
            origin = MediaListOrigin.ROOT,
        )

        assertEquals(
            rootAnime,
            MediaListScreenIdentity(42L, null, KeyUtil.ANIME, MediaListOrigin.ROOT),
        )
        assertNotEquals(rootAnime, rootAnime.copy(userId = 43L))
        assertNotEquals(rootAnime, rootAnime.copy(mediaType = KeyUtil.MANGA))
        assertNotEquals(rootAnime, rootAnime.copy(origin = MediaListOrigin.PUSHED))

        val nameOnlyOwner = rootAnime.copy(userId = 0L, userName = "owner")
        assertNotEquals(nameOnlyOwner, nameOnlyOwner.copy(userName = "other"))
    }
}
