package com.mxt.anitrend.viewmodel

import android.content.SharedPreferences
import androidx.lifecycle.ViewModelStore
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.never
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var userRepository: UserRepository
    private lateinit var settings: Settings
    private var preferenceListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        userRepository = mock(UserRepository::class.java)
        settings = mock(Settings::class.java)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `one preference listener refreshes the immutable ui preference snapshot`() = runTest {
        stubPreferences(theme = "light", language = "en", listViewStyle = 0, displayAdultContent = false)
        val viewModel = createViewModel()
        stubPreferences(theme = "black", language = "fr", listViewStyle = 1, displayAdultContent = true)

        preferenceListener!!.onSharedPreferenceChanged(null, "application_theme")

        assertEquals(UiPreferences("black", "fr", 1, true), viewModel.uiPreferences.value)
        verify(settings, times(1)).registerOnSharedPreferenceChangeListener(any())
        verify(userRepository, never()).getCurrentUser(asHtml = false)
    }

    @Test
    fun `clearing the view model unregisters the preference listener`() {
        stubPreferences()
        val viewModel = createViewModel()
        val viewModelStore = ViewModelStore()
        viewModelStore.put("main", viewModel)

        viewModelStore.clear()

        verify(settings).unregisterOnSharedPreferenceChangeListener(preferenceListener)
    }

    @Test
    fun `loadCurrentUser emits Success from repository result`() = runTest {
        stubPreferences()
        val user = User().apply {
            id = 1L
            name = "MainUser"
        }
        `when`(userRepository.getCurrentUser(asHtml = false)).thenReturn(Result.success(user))

        val viewModel = createViewModel()
        viewModel.loadCurrentUser()

        val state = viewModel.state.value as MainViewModel.UiState.Success
        assertEquals(1L, state.user.id)
        assertEquals("MainUser", state.user.name)
    }

    @Test
    fun `loadCurrentUser emits Error from repository failure`() = runTest {
        stubPreferences()
        `when`(userRepository.getCurrentUser(asHtml = false))
            .thenReturn(Result.failure(RuntimeException("Network failed")))

        val viewModel = createViewModel()
        viewModel.loadCurrentUser()

        val state = viewModel.state.value as MainViewModel.UiState.Error
        assertEquals("Network failed", state.message)
    }

    private fun createViewModel(): MainViewModel = MainViewModel(
        userRepository = userRepository,
        settings = settings,
    )

    private fun stubPreferences(
        theme: String = "light",
        language: String? = "en",
        listViewStyle: Int = 0,
        displayAdultContent: Boolean = false,
    ) {
        `when`(settings.theme).thenReturn(theme)
        `when`(settings.userLanguage).thenReturn(language)
        `when`(settings.mediaListStyle).thenReturn(listViewStyle)
        `when`(settings.displayAdultContent).thenReturn(displayAdultContent)
        doAnswer { invocation ->
            preferenceListener = invocation.getArgument(0)
            null
        }.`when`(settings).registerOnSharedPreferenceChangeListener(any())
    }
}
