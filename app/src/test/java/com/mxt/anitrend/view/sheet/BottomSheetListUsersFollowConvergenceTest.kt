package com.mxt.anitrend.view.sheet

import com.mxt.anitrend.domain.model.UserRecord
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.ui.user.UserRowUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies that committed follow state updates immutable row projections while failed,
 * unrelated, and already-converged records leave them unchanged.
 */
class BottomSheetListUsersFollowConvergenceTest {

    @Test
    fun `successful follow converges row projection without mutating source entity`() {
        val source = user(7L, isFollowing = false)
        val row = source.toRowState()

        val committed = row.withCommittedFollowState(record(7L, isFollowing = true))

        assertTrue(committed?.isFollowing == true)
        assertFalse(row.isFollowing)
        assertFalse(source.isFollowing)
    }

    @Test
    fun `successful unfollow converges row projection without mutating source entity`() {
        val source = user(7L, isFollowing = true)
        val row = source.toRowState()

        val committed = row.withCommittedFollowState(record(7L, isFollowing = false))

        assertFalse(committed?.isFollowing == true)
        assertTrue(row.isFollowing)
        assertTrue(source.isFollowing)
    }

    @Test
    fun `failed toggle leaves displayed state unchanged when store has no committed record`() {
        val source = user(7L, isFollowing = false)
        val row = source.toRowState()

        assertNull(row.withCommittedFollowState(record = null))
        assertFalse(row.isFollowing)
        assertFalse(source.isFollowing)
    }

    @Test
    fun `already converged row is not replaced`() {
        val row = user(7L, isFollowing = true).toRowState()

        assertNull(row.withCommittedFollowState(record(7L, isFollowing = true)))
        assertTrue(row.isFollowing)
    }

    @Test
    fun `record for unrelated user leaves row unchanged`() {
        val source = user(7L, isFollowing = false)
        val row = source.toRowState()

        assertNull(row.withCommittedFollowState(record(9L, isFollowing = true)))
        assertFalse(row.isFollowing)
        assertFalse(source.isFollowing)
    }

    private fun UserBase.toRowState(): UserRowUiState = UserRowUiState(
        model = this,
        name = name,
        avatar = avatar,
        isFollowing = isFollowing,
    )

    private fun user(
        id: Long,
        isFollowing: Boolean,
    ): UserBase = UserBase(name = "user-$id", isFollowing = isFollowing).apply {
        this.id = id
    }

    private fun record(
        id: Long,
        isFollowing: Boolean,
    ): UserRecord = UserRecord(
        id = id,
        name = "user-$id",
        avatar = "avatar-$id",
        banner = "banner-$id",
        isFollowing = isFollowing,
        revision = 1L,
    )
}
