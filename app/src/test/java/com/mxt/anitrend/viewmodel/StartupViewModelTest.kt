package com.mxt.anitrend.viewmodel

import android.content.Context
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.JobSchedulerUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.migration.contract.IMigrationUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

@OptIn(ExperimentalCoroutinesApi::class)
class StartupViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `startup runs scheduling auth validation and migrations once for its owner`() = runTest(dispatcher) {
        val settings = mock(Settings::class.java)
        `when`(settings.isFreshInstall).thenReturn(false)
        `when`(settings.isAuthenticated).thenReturn(true)
        val userRepository = mock(UserRepository::class.java)
        val scheduler = mock(JobSchedulerUtil::class.java)
        val activityContext = mock(Context::class.java)
        val applicationContext = mock(Context::class.java)
        `when`(activityContext.applicationContext).thenReturn(applicationContext)
        val operations = mutableListOf<String>()
        doAnswer {
            operations += "schedule"
            Unit
        }.`when`(scheduler).startUpdateJob(applicationContext, true)
        val migrations = object : IMigrationUtil {
            override fun applyMigration(): Boolean {
                operations += "migrate"
                return true
            }
        }
        var invalidatedContext: Context? = null
        val viewModel = StartupViewModel(
            settings = settings,
            userRepository = userRepository,
            scheduler = scheduler,
            migrationUtil = migrations,
            context = activityContext,
            ioDispatcher = dispatcher,
            invalidateAuth = {
                operations += "invalidate"
                invalidatedContext = it
            },
        )

        viewModel.start()
        viewModel.start()
        advanceUntilIdle()

        assertEquals(listOf("schedule", "invalidate", "migrate"), operations)
        assertEquals(applicationContext, invalidatedContext)
        assertEquals(StartupViewModel.UiState.Ready, viewModel.state.value)
        assertTrue(viewModel.consumeNavigation())
        assertFalse(viewModel.consumeNavigation())
        verify(scheduler, times(1)).startUpdateJob(applicationContext, true)
    }

    @Test
    fun `failed migration keeps startup blocked until the failure is acknowledged`() = runTest(dispatcher) {
        val settings = mock(Settings::class.java)
        `when`(settings.isFreshInstall).thenReturn(false)
        `when`(settings.isAuthenticated).thenReturn(false)
        var migrationCount = 0
        val viewModel = StartupViewModel(
            settings = settings,
            userRepository = mock(UserRepository::class.java),
            scheduler = mock(JobSchedulerUtil::class.java),
            migrationUtil = object : IMigrationUtil {
                override fun applyMigration(): Boolean {
                    migrationCount += 1
                    return false
                }
            },
            context = mock(Context::class.java),
            ioDispatcher = dispatcher,
        )

        viewModel.start()
        advanceUntilIdle()

        assertEquals(1, migrationCount)
        assertEquals(StartupViewModel.UiState.MigrationFailed, viewModel.state.value)
        assertFalse(viewModel.consumeNavigation())
    }

    @Test
    fun `fresh install skips update migrations but remains ready to enter onboarding`() = runTest(dispatcher) {
        val settings = mock(Settings::class.java)
        `when`(settings.isFreshInstall).thenReturn(true)
        `when`(settings.isAuthenticated).thenReturn(false)
        var migrationCount = 0
        val viewModel = StartupViewModel(
            settings = settings,
            userRepository = mock(UserRepository::class.java),
            scheduler = mock(JobSchedulerUtil::class.java),
            migrationUtil = object : IMigrationUtil {
                override fun applyMigration(): Boolean {
                    migrationCount += 1
                    return true
                }
            },
            context = mock(Context::class.java),
            ioDispatcher = dispatcher,
        )

        viewModel.start()
        advanceUntilIdle()

        assertEquals(0, migrationCount)
        assertEquals(StartupViewModel.UiState.Ready, viewModel.state.value)
    }
}
