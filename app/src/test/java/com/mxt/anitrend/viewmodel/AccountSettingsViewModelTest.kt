package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.domain.user.model.UserSettingsRecord
import com.mxt.anitrend.domain.user.model.UserSettingsUpdate
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.model.entity.anilist.meta.MediaListOptions
import com.mxt.anitrend.model.entity.anilist.meta.UserOptions
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Focused tests for the account settings ViewModel: cache seeding, sparse
 * dirty tracking, server refresh, save/merge state reduction, failure
 * retention, duplicate-save protection and discard.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountSettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // ── seeding ──

    @Test
    fun `state seeds from the cached current user`() {
        val user = createUser(about = "Cached bio")
        val viewModel = createViewModel(cachedUser = user)

        val state = viewModel.state.value
        assertEquals("Cached bio", state.about)
        assertEquals("blue", state.profileColor)
        assertEquals("POINT_10", state.scoreFormat)
        assertEquals("ROMAJI", state.titleLanguage)
        assertEquals("CUSTOM", state.rowOrder)
        assertEquals(true, state.airingNotifications)
        assertEquals(false, state.displayAdultContent)
        assertFalse(state.hasDirtyFields)
    }

    @Test
    fun `state seeds with defaults when the cache is missing`() {
        val viewModel = createViewModel(cachedUser = null)

        val state = viewModel.state.value
        assertEquals("", state.about)
        assertNull(state.profileColor)
        assertEquals(AccountSettingsOptions.DEFAULT_SCORE_FORMAT, state.scoreFormat)
        assertEquals(AccountSettingsOptions.DEFAULT_TITLE_LANGUAGE, state.titleLanguage)
        assertNull(state.rowOrder)
        assertEquals(false, state.airingNotifications)
        assertEquals(false, state.displayAdultContent)
        assertFalse(state.hasDirtyFields)
    }

    // ── constrained setters ──

    @Test
    fun `setters accept only constrained values`() {
        val viewModel = createViewModel(cachedUser = createUser())

        viewModel.setProfileColor("not-a-color")
        viewModel.setScoreFormat("not-a-format")
        viewModel.setTitleLanguage("not-a-language")
        viewModel.setRowOrder("arbitrary free text")

        val state = viewModel.state.value
        assertEquals("blue", state.profileColor)
        assertEquals("POINT_10", state.scoreFormat)
        assertEquals("ROMAJI", state.titleLanguage)
        assertEquals("CUSTOM", state.rowOrder)
        assertFalse(state.hasDirtyFields)

        viewModel.setProfileColor("purple")
        viewModel.setScoreFormat("POINT_5")
        viewModel.setTitleLanguage("NATIVE")
        viewModel.setRowOrder(AccountSettingsOptions.ROW_ORDER_CUSTOM)

        val updated = viewModel.state.value
        assertEquals("purple", updated.profileColor)
        assertEquals("POINT_5", updated.scoreFormat)
        assertEquals("NATIVE", updated.titleLanguage)
        assertEquals("CUSTOM", updated.rowOrder)
    }

    // ── no-op constrained selections ──

    @Test
    fun `selecting the current constrained value does not mark the field dirty`() {
        val viewModel = createViewModel(cachedUser = createUser())

        viewModel.setProfileColor("blue")
        viewModel.setScoreFormat("POINT_10")
        viewModel.setTitleLanguage("ROMAJI")
        viewModel.setRowOrder(AccountSettingsOptions.ROW_ORDER_CUSTOM)

        val state = viewModel.state.value
        assertFalse(state.profileColorDirty)
        assertFalse(state.scoreFormatDirty)
        assertFalse(state.titleLanguageDirty)
        assertFalse(state.rowOrderDirty)
        assertFalse(state.hasDirtyFields)
    }

    @Test
    fun `re selecting a pending value keeps the edit dirty`() {
        val viewModel = createViewModel(cachedUser = createUser())

        viewModel.setProfileColor("purple")
        assertTrue(viewModel.state.value.profileColorDirty)

        // Re-selecting the same pending value must not clear the pending edit.
        viewModel.setProfileColor("purple")

        val state = viewModel.state.value
        assertEquals("purple", state.profileColor)
        assertTrue(state.profileColorDirty)
        assertTrue(state.hasDirtyFields)
    }

    @Test
    fun `no-op selection keeps the error message and other dirty fields intact`() = runTest {
        val repository = createRepository(cachedUser = createUser())
        val viewModel = createViewModel(repository = repository)
        viewModel.setAbout("New bio")
        doReturn(Result.failure<UserSettingsRecord>(RuntimeException("Server exploded")))
            .`when`(repository)
            .updateUser(UserSettingsUpdate(about = "New bio"))
        viewModel.save()
        assertEquals("Server exploded", viewModel.state.value.errorMessage)

        // Selecting the seeded value is a no-op: it must not clear the error
        // or the unrelated pending about edit.
        viewModel.setProfileColor("blue")

        val state = viewModel.state.value
        assertEquals("Server exploded", state.errorMessage)
        assertEquals("New bio", state.about)
        assertTrue(state.aboutDirty)
        assertFalse(state.profileColorDirty)
    }

    // ── sparse dirty payload ──

    @Test
    fun `save sends only the dirty fields in the sparse update`() = runTest {
        val repository = createRepository(cachedUser = createUser())
        val viewModel = createViewModel(repository = repository)

        viewModel.setAbout("New bio")
        viewModel.setScoreFormat("POINT_5")
        val sparse = UserSettingsUpdate(about = "New bio", scoreFormat = "POINT_5")
        doReturn(Result.success(serverRecord())).`when`(repository).updateUser(sparse)

        viewModel.save()

        verify(repository).updateUser(sparse)
        assertFalse(viewModel.state.value.hasDirtyFields)
    }

    @Test
    fun `save with no dirty fields does not call the repository`() = runTest {
        val repository = createRepository(cachedUser = createUser())
        val viewModel = createViewModel(repository = repository)

        viewModel.save()
        verify(repository, never()).updateUser(UserSettingsUpdate())
    }

    @Test
    fun `sparse update omits adult content when flavor disallows the field`() {
        val state = AccountSettingsUiState(
            about = "New bio",
            aboutDirty = true,
            displayAdultContent = true,
            displayAdultContentDirty = true,
        )

        assertEquals(
            UserSettingsUpdate(about = "New bio"),
            state.toSparseUserSettingsUpdate(adultContentAllowed = false),
        )
    }

    // ── successful save ──

    @Test
    fun `successful save reduces the form and syncs returned adult value locally`() = runTest {
        val repository = createRepository(cachedUser = createUser())
        val settings = createSettings()
        val viewModel = createViewModel(repository = repository, settings = settings)
        viewModel.setAbout("New bio")
        viewModel.setProfileColor("purple")
        viewModel.setDisplayAdultContent(true)
        val sparse = UserSettingsUpdate(about = "New bio", profileColor = "purple", displayAdultContent = true)
        doReturn(
            Result.success(
                serverRecord(
                    about = "New bio",
                    profileColor = "purple",
                    displayAdultContent = true,
                ),
            ),
        ).`when`(repository).updateUser(sparse)

        viewModel.save()

        val state = viewModel.state.value
        assertEquals("New bio", state.about)
        assertEquals("purple", state.profileColor)
        assertEquals(true, state.displayAdultContent)
        assertFalse(state.hasDirtyFields)
        assertFalse(state.isSaving)
        assertNull(state.errorMessage)
        verify(settings).displayAdultContent = true
    }

    @Test
    fun `adult setting changes are rejected when the flavor disallows the field`() = runTest {
        val repository = createRepository(cachedUser = createUser())
        val settings = createSettings()
        val viewModel = createViewModel(
            repository = repository,
            settings = settings,
            adultContentAllowed = false,
        )
        viewModel.setDisplayAdultContent(true)
        viewModel.setAbout("New bio")
        val sparse = UserSettingsUpdate(about = "New bio")
        doReturn(Result.success(serverRecord())).`when`(repository).updateUser(sparse)

        viewModel.save()

        assertFalse(viewModel.state.value.displayAdultContentDirty)
        verify(repository).updateUser(sparse)
        verify(settings, never()).displayAdultContent = true
    }

    @Test
    fun `guest account settings never fetch or submit server fields`() = runTest {
        val repository = createRepository(cachedUser = createUser())
        val settings = createSettings(isAuthenticated = false)
        val viewModel = createViewModel(repository = repository, settings = settings)

        viewModel.refresh()
        viewModel.setAbout("Guest edit")
        viewModel.setDisplayAdultContent(true)
        viewModel.save()

        verify(repository, never()).getCurrentUser(asHtml = false)
        verify(repository, never()).updateUser(UserSettingsUpdate(about = "Guest edit"))
        assertFalse(viewModel.state.value.hasDirtyFields)
        verify(settings, never()).displayAdultContent = true
    }

    @Test
    fun `successful refresh syncs returned adult preference locally`() = runTest {
        val repository = createRepository(cachedUser = createUser())
        val settings = createSettings()
        val viewModel = createViewModel(repository = repository, settings = settings)
        doReturn(Result.success(createUser(displayAdultContent = true)))
            .`when`(repository)
            .getCurrentUser(asHtml = false)

        viewModel.refresh()

        verify(settings).displayAdultContent = true
        assertEquals(true, viewModel.state.value.displayAdultContent)
    }

    // ── failed save ──

    @Test
    fun `failed save keeps the edits and reports the error`() = runTest {
        val repository = createRepository(cachedUser = createUser())
        val settings = createSettings()
        val viewModel = createViewModel(repository = repository, settings = settings)
        viewModel.setAbout("New bio")
        doReturn(Result.failure<UserSettingsRecord>(RuntimeException("Server exploded")))
            .`when`(repository)
            .updateUser(UserSettingsUpdate(about = "New bio"))

        viewModel.save()

        val state = viewModel.state.value
        assertEquals("New bio", state.about)
        assertTrue(state.aboutDirty)
        assertFalse(state.isSaving)
        assertEquals("Server exploded", state.errorMessage)
        verify(settings, never()).displayAdultContent = true
    }

    @Test
    fun `retry after failed save repeats the dirty mutation without refreshing`() = runTest {
        val repository = createRepository(cachedUser = createUser())
        val viewModel = createViewModel(repository = repository)
        val sparse = UserSettingsUpdate(about = "New bio")
        viewModel.setAbout("New bio")
        doReturn(Result.failure<UserSettingsRecord>(RuntimeException("Server exploded")))
            .`when`(repository)
            .updateUser(sparse)

        viewModel.save()
        doReturn(Result.success(serverRecord(about = "New bio"))).`when`(repository).updateUser(sparse)

        viewModel.retry()

        verify(repository, times(2)).updateUser(sparse)
        verify(repository, never()).getCurrentUser(asHtml = false)
        assertFalse(viewModel.state.value.hasDirtyFields)
        assertNull(viewModel.state.value.errorMessage)
    }

    @Test
    fun `retry after failed refresh repeats refresh without submitting a dirty draft`() = runTest {
        val repository = createRepository(cachedUser = createUser())
        val viewModel = createViewModel(repository = repository)
        viewModel.setAbout("Draft bio")
        doReturn(Result.failure<User>(RuntimeException("Network down")))
            .`when`(repository)
            .getCurrentUser(asHtml = false)

        viewModel.refresh()
        doReturn(Result.success(createUser(about = "Server bio")))
            .`when`(repository)
            .getCurrentUser(asHtml = false)

        viewModel.retry()

        verify(repository, times(2)).getCurrentUser(asHtml = false)
        verify(repository, never()).updateUser(UserSettingsUpdate(about = "Draft bio"))
        assertEquals("Server bio", viewModel.state.value.about)
        assertFalse(viewModel.state.value.hasDirtyFields)
    }

    // ── duplicate-save protection ──

    @Test
    fun `duplicate save calls are ignored while a save is in flight`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = createRepository(cachedUser = createUser())
        val viewModel = createViewModel(repository = repository)
        viewModel.setAbout("New bio")
        val sparse = UserSettingsUpdate(about = "New bio")
        doReturn(Result.success(serverRecord(about = "New bio"))).`when`(repository).updateUser(sparse)

        viewModel.save()
        viewModel.save()

        // Nothing has executed yet: the launch is queued on the controlled main dispatcher.
        verify(repository, never()).updateUser(sparse)
        assertTrue(viewModel.state.value.isSaving)

        // The single queued save runs; the second call was rejected by the guard.
        advanceUntilIdle()
        verify(repository, times(1)).updateUser(sparse)
        assertFalse(viewModel.state.value.isSaving)
        assertFalse(viewModel.state.value.hasDirtyFields)
    }

    // ── edits during save ──

    @Test
    fun `fields edited while saving keep their edits when the save completes`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = createRepository(cachedUser = createUser())
        val viewModel = createViewModel(repository = repository)
        viewModel.setAbout("New bio")
        viewModel.setProfileColor("purple")
        val sparse = UserSettingsUpdate(about = "New bio", profileColor = "purple")
        doReturn(Result.success(serverRecord(about = "New bio", profileColor = "purple")))
            .`when`(repository)
            .updateUser(sparse)

        viewModel.save()
        // Edit a field that was not part of the in-flight save.
        viewModel.setTitleLanguage("ENGLISH")
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals("New bio", state.about)
        assertFalse(state.aboutDirty)
        assertEquals("purple", state.profileColor)
        assertFalse(state.profileColorDirty)
        // The mid-save edit survives and stays dirty for the next save.
        assertEquals("ENGLISH", state.titleLanguage)
        assertTrue(state.titleLanguageDirty)
        assertTrue(state.hasDirtyFields)
    }

    // ── discard ──

    @Test
    fun `discard resets the form to the cached values and clears dirty flags`() {
        val repository = createRepository(cachedUser = createUser(about = "Cached bio"))
        val viewModel = createViewModel(repository = repository)
        viewModel.setAbout("Uncommitted bio")
        viewModel.setProfileColor("purple")
        assertTrue(viewModel.state.value.hasDirtyFields)

        viewModel.discard()

        val state = viewModel.state.value
        assertEquals("Cached bio", state.about)
        assertEquals("blue", state.profileColor)
        assertFalse(state.hasDirtyFields)
        assertNull(state.errorMessage)
    }

    // ── refresh ──

    @Test
    fun `refresh reseeds the form from the server response`() = runTest {
        val repository = createRepository(cachedUser = createUser(about = "Cached bio"))
        val viewModel = createViewModel(repository = repository)
        doReturn(Result.success(createUser(about = "Server bio", profileColor = "green")))
            .`when`(repository)
            .getCurrentUser(asHtml = false)

        viewModel.refresh()

        val state = viewModel.state.value
        assertEquals("Server bio", state.about)
        assertEquals("green", state.profileColor)
        assertFalse(state.isLoading)
        assertFalse(state.hasDirtyFields)
    }

    @Test
    fun `failed refresh keeps the current form and reports the error`() = runTest {
        val repository = createRepository(cachedUser = createUser(about = "Cached bio"))
        val viewModel = createViewModel(repository = repository)
        doReturn(Result.failure<User>(RuntimeException("Network down")))
            .`when`(repository)
            .getCurrentUser(asHtml = false)

        viewModel.refresh()

        val state = viewModel.state.value
        assertEquals("Cached bio", state.about)
        assertFalse(state.isLoading)
        assertEquals("Network down", state.errorMessage)
    }

    @Test
    fun `refresh while a refresh is in flight is ignored`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = createRepository(cachedUser = createUser())
        val viewModel = createViewModel(repository = repository)
        doReturn(Result.success(createUser(about = "Server bio")))
            .`when`(repository)
            .getCurrentUser(asHtml = false)

        viewModel.refresh()
        viewModel.refresh()

        // Nothing has executed yet: the launch is queued on the controlled main dispatcher.
        verify(repository, never()).getCurrentUser(asHtml = false)
        assertTrue(viewModel.state.value.isLoading)

        // The single queued refresh runs; the second call was rejected by the guard.
        advanceUntilIdle()
        verify(repository, times(1)).getCurrentUser(asHtml = false)
        assertFalse(viewModel.state.value.isLoading)
        assertEquals("Server bio", viewModel.state.value.about)
    }

    // ── helpers ──

    private fun createViewModel(
        repository: UserRepository = createRepository(),
        cachedUser: User? = null,
        settings: Settings = createSettings(),
        adultContentAllowed: Boolean = true,
    ): AccountSettingsViewModel {
        if (cachedUser != null) {
            `when`(repository.cachedCurrentUser).thenReturn(cachedUser)
        }
        return AccountSettingsViewModel(
            userRepository = repository,
            settings = settings,
            adultContentAllowed = adultContentAllowed,
            ioDispatcher = UnconfinedTestDispatcher(),
        )
    }

    private fun createSettings(isAuthenticated: Boolean = true): Settings = mock(Settings::class.java).apply {
        `when`(this.isAuthenticated).thenReturn(isAuthenticated)
    }

    private fun createRepository(cachedUser: User? = null): UserRepository {
        val repository = mock(UserRepository::class.java)
        `when`(repository.cachedCurrentUser).thenReturn(cachedUser)
        return repository
    }

    private fun createUser(
        about: String? = "Cached bio",
        profileColor: String? = "blue",
        titleLanguage: String? = "ROMAJI",
        rowOrder: String? = "CUSTOM",
        displayAdultContent: Boolean = false,
    ): User = User().also {
        it.id = 7L
        it.name = "mxt"
        it.about = about
        it.options = UserOptions(
            titleLanguage = titleLanguage,
            isDisplayAdultContent = displayAdultContent,
            isAiringNotifications = true,
            profileColor = profileColor,
        )
        it.mediaListOptions = MediaListOptions(scoreFormat = "POINT_10", rowOrder = rowOrder)
    }

    private fun serverRecord(
        about: String? = "New bio",
        profileColor: String? = "purple",
        titleLanguage: String? = "NATIVE",
        displayAdultContent: Boolean? = true,
        airingNotifications: Boolean? = false,
        scoreFormat: String? = "POINT_5",
        rowOrder: String? = "CUSTOM",
    ): UserSettingsRecord = UserSettingsRecord(
        id = 7L,
        about = about,
        titleLanguage = titleLanguage,
        displayAdultContent = displayAdultContent,
        airingNotifications = airingNotifications,
        profileColor = profileColor,
        scoreFormat = scoreFormat,
        rowOrder = rowOrder,
    )

    class MainDispatcherRule(
        private val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
    ) : TestWatcher() {
        override fun starting(description: Description) {
            Dispatchers.setMain(dispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }
}
