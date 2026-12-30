package com.mxt.anitrend.view.activity.base

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import androidx.lifecycle.SavedStateHandle
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.activity.base.OnboardingViewModel.OnboardingPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class OnboardingViewModelTest {
    @Test
    fun `guest completion is limited to the final page and navigation is once per owner`() {
        val settings = settings(freshInstall = true)
        val savedState = SavedStateHandle()
        val viewModel = OnboardingViewModel(settings, savedState, mock(UserRepository::class.java))

        viewModel.continueAsGuest()
        assertFalse(viewModel.state.value.completed)
        assertTrue(settings.isFreshInstall)

        viewModel.onPageChanged(OnboardingPage.START)
        viewModel.continueAsGuest()

        assertTrue(viewModel.state.value.completed)
        assertFalse(settings.isFreshInstall)
        assertTrue(viewModel.consumeNavigation())
        assertFalse(viewModel.consumeNavigation())

        val recreatedOwner = OnboardingViewModel(settings, savedState, mock(UserRepository::class.java))
        assertTrue(recreatedOwner.state.value.completed)
        assertTrue(recreatedOwner.consumeNavigation())
    }

    @Test
    fun `canceled OAuth keeps page four and fresh install state`() {
        val settings = settings(freshInstall = true)
        val viewModel = OnboardingViewModel(settings, SavedStateHandle(), mock(UserRepository::class.java))
        viewModel.onPageChanged(OnboardingPage.START)
        assertTrue(viewModel.beginConnection())

        viewModel.onConnectionResult(success = false)

        assertEquals(OnboardingPage.START, viewModel.state.value.page)
        assertFalse(viewModel.state.value.connecting)
        assertFalse(viewModel.state.value.completed)
        assertTrue(settings.isFreshInstall)
        assertFalse(viewModel.consumeNavigation())
    }

    @Test
    fun `successful OAuth completes only after the current user is loaded`() {
        val settings = settings(freshInstall = true, authenticated = true)
        val userRepository = mock(UserRepository::class.java)
        val viewModel = OnboardingViewModel(settings, SavedStateHandle(), userRepository)
        viewModel.onPageChanged(OnboardingPage.START)

        viewModel.onConnectionResult(success = true)

        assertFalse(viewModel.state.value.completed)
        assertTrue(settings.isFreshInstall)

        val user = User().apply {
            id = 17L
            name = "reader"
        }
        `when`(userRepository.cachedCurrentUser).thenReturn(user)
        viewModel.onConnectionResult(success = true)

        assertTrue(viewModel.state.value.completed)
        assertFalse(settings.isFreshInstall)
    }

    private fun settings(freshInstall: Boolean, authenticated: Boolean = false): Settings {
        val values = mutableMapOf(
            "_freshInstall" to freshInstall,
            "_isAuthenticated" to authenticated,
        )
        val preferences = mock(SharedPreferences::class.java)
        val editor = mock(SharedPreferences.Editor::class.java)
        `when`(preferences.getBoolean(anyString(), anyBoolean())).thenAnswer { invocation ->
            values[invocation.getArgument<String>(0)] ?: invocation.getArgument(1)
        }
        `when`(preferences.edit()).thenReturn(editor)
        doAnswer { invocation ->
            values[invocation.getArgument<String>(0)] = invocation.getArgument(1)
            editor
        }.`when`(editor).putBoolean(anyString(), anyBoolean())
        return Settings(
            context = mock(Context::class.java),
            resources = mock(Resources::class.java),
            preferences = preferences,
        )
    }
}
