package com.mxt.anitrend.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.base.custom.async.WebTokenRequest
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.JobSchedulerUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.migration.MigrationUtil
import com.mxt.anitrend.util.migration.Migrations
import com.mxt.anitrend.util.migration.contract.IMigrationUtil
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

/** Owns one startup pass for its ViewModel owner, independent of Activity resume cycles. */
class StartupViewModel(
    private val settings: Settings,
    private val userRepository: UserRepository,
    private val scheduler: JobSchedulerUtil,
    private val migrationUtil: IMigrationUtil,
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val invalidateAuth: (Context) -> Unit = { WebTokenRequest.invalidateInstance(it) },
) : ViewModel() {
    enum class UiState {
        Initializing,
        Ready,
        MigrationFailed,
    }

    private val applicationContext = context.applicationContext ?: context
    private val _state = MutableStateFlow(UiState.Initializing)
    val state = _state.asStateFlow()

    private var started = false
    private var navigationConsumed = false

    fun start() {
        if (started) return
        started = true
        viewModelScope.launch(ioDispatcher) {
            runCatching { scheduler.startUpdateJob(applicationContext, true) }
                .onFailure { Timber.e(it, "Unable to schedule startup update check") }
            if (settings.isAuthenticated && userRepository.cachedCurrentUser == null) {
                runCatching { invalidateAuth(applicationContext) }
                    .onFailure { Timber.e(it, "Unable to invalidate stale authentication") }
            }
            val migrationSucceeded = if (settings.isFreshInstall) {
                true
            } else {
                runCatching { migrationUtil.applyMigration() }
                    .onFailure { Timber.e(it, "Startup migration failed") }
                    .getOrDefault(false)
            }
            _state.value = if (migrationSucceeded) UiState.Ready else UiState.MigrationFailed
        }
    }

    /** Returns true once per ViewModel owner after startup has reached its destination. */
    fun consumeNavigation(): Boolean {
        if (_state.value != UiState.Ready || navigationConsumed) return false
        navigationConsumed = true
        return true
    }

    companion object {
        /** The retained migration plan, in the same order used by the former SplashActivity path. */
        fun createMigrationUtil(context: Context): IMigrationUtil {
            val applicationContext = context.applicationContext ?: context
            return MigrationUtil.Builder()
                .addMigration(Migrations.MIGRATION_101_108)
                .addMigration(Migrations.MIGRATION_109_134)
                .addMigration(Migrations.MIGRATION_135_136)
                .addMigration(Migrations.MIGRATION_18400_18500)
                .addMigration(Migrations.MIGRATION_1090700_1090800)
                .build(applicationContext)
        }
    }
}
