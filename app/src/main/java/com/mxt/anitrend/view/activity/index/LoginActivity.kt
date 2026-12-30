package com.mxt.anitrend.view.activity.index

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.async.WebTokenRequest
import com.mxt.anitrend.model.api.retro.ServiceFactory
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.ui.auth.LoginScreen
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.JobSchedulerUtil
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.ShortcutUtil
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.view.activity.CommonActivity
import com.mxt.anitrend.viewmodel.LoginAuthState
import com.mxt.anitrend.viewmodel.LoginAuthViewModel
import com.mxt.anitrend.viewmodel.LoginUserViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import timber.log.Timber

/** Hosts the existing OAuth models; only a loaded current user completes the connection result. */
class LoginActivity : CommonActivity() {
    private val authViewModel: LoginAuthViewModel by viewModel()
    private val userViewModel: LoginUserViewModel by viewModel()
    private val scheduler: JobSchedulerUtil by inject()
    private val markwon by lazy { createRouteMarkwon(this) }
    private var model: User? = null
    private var busy by mutableStateOf(false)
    private var errorMessage by mutableStateOf<String?>(null)
    private var pendingAuthRedirect: String? = null
    private var submittedAuthRedirect: String? = null
    private var successDelivered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingAuthRedirect = if (savedInstanceState?.containsKey(KEY_PENDING_AUTH_REDIRECT) == true) {
            savedInstanceState.getString(KEY_PENDING_AUTH_REDIRECT)
        } else {
            intent?.data?.toString()
        }
        submittedAuthRedirect = savedInstanceState?.getString(KEY_SUBMITTED_AUTH_REDIRECT)
        successDelivered = savedInstanceState?.getBoolean(KEY_SUCCESS_DELIVERED) ?: false
        if (successDelivered) {
            setResult(RESULT_OK)
            finish()
            return
        }
        setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                LoginScreen(
                    busy = busy,
                    errorMessage = errorMessage,
                    markwon = markwon,
                    onSignIn = ::openAuthorization,
                    onCancel = ::finish,
                )
            }
        }
        authViewModel.authState.observe(this) { authState ->
            when (authState) {
                LoginAuthState.Loading -> Unit
                LoginAuthState.Success -> {
                    settings.isAuthenticated = true
                    busy = true
                    userViewModel.loadCurrentUser()
                }
                is LoginAuthState.Failure -> {
                    settings.isAuthenticated = false
                    pendingAuthRedirect = null
                    submittedAuthRedirect = null
                    busy = false
                    errorMessage = if (!authState.error.isNullOrBlank() && !authState.errorDescription.isNullOrBlank()) {
                        "${authState.error}\n${authState.errorDescription}"
                    } else {
                        authState.errorDescription ?: getString(R.string.text_error_auth_login)
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                processPendingAuthRedirect()
                userViewModel.state.collect { state ->
                    when (state) {
                        LoginUserViewModel.UiState.Loading -> Unit
                        is LoginUserViewModel.UiState.Success -> {
                            if (!successDelivered) {
                                successDelivered = true
                                pendingAuthRedirect = null
                                submittedAuthRedirect = null
                                model = state.user
                                scheduleJobAndShortcuts()
                                setResult(RESULT_OK)
                                finish()
                            }
                        }
                        is LoginUserViewModel.UiState.Error -> {
                            WebTokenRequest.invalidateInstance(applicationContext)
                            settings.isAuthenticated = false
                            pendingAuthRedirect = null
                            submittedAuthRedirect = null
                            busy = false
                            errorMessage = state.message
                            Timber.e(state.message)
                        }
                    }
                }
            }
        }
        if (savedInstanceState != null && settings.isAuthenticated && authViewModel.authState.value == null) {
            pendingAuthRedirect = null
            userViewModel.loadCurrentUser()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!settings.isAuthenticated && pendingAuthRedirect == null && intent?.data == null) busy = false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(KEY_PENDING_AUTH_REDIRECT, pendingAuthRedirect)
        outState.putString(KEY_SUBMITTED_AUTH_REDIRECT, submittedAuthRedirect)
        outState.putBoolean(KEY_SUCCESS_DELIVERED, successDelivered)
        super.onSaveInstanceState(outState)
    }

    private fun openAuthorization() {
        if (busy) return
        busy = true
        errorMessage = null
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ServiceFactory.API_AUTH_LINK)))
        } catch (exception: Exception) {
            Timber.e(exception)
            busy = false
            errorMessage = getString(R.string.text_unknown_error)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.toString()?.let { pendingAuthRedirect = it }
        processPendingAuthRedirect()
    }

    private fun processPendingAuthRedirect() {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        val redirect = pendingAuthRedirect ?: return
        if (redirect == submittedAuthRedirect && authViewModel.authState.value != null) return
        if (settings.isAuthenticated) return
        submittedAuthRedirect = redirect
        busy = true
        errorMessage = null
        authViewModel.authenticate(redirect)
    }

    private fun scheduleJobAndShortcuts() {
        scheduler.scheduleNotificationJob(applicationContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            ShortcutUtil.createShortcuts(
                this,
                ShortcutUtil.ShortcutBuilder().setShortcutType(KeyUtil.SHORTCUT_NOTIFICATION).build(),
                ShortcutUtil.ShortcutBuilder().setShortcutType(KeyUtil.SHORTCUT_MY_ANIME).setShortcutParams(userShortcutBundle(model, KeyUtil.ANIME)).build(),
                ShortcutUtil.ShortcutBuilder().setShortcutType(KeyUtil.SHORTCUT_MY_MANGA).setShortcutParams(userShortcutBundle(model, KeyUtil.MANGA)).build(),
                ShortcutUtil.ShortcutBuilder().setShortcutType(KeyUtil.SHORTCUT_PROFILE).setShortcutParams(userShortcutBundle(model, null)).build(),
                ShortcutUtil.ShortcutBuilder().setShortcutType(KeyUtil.SHORTCUT_AIRING).build(),
                ShortcutUtil.ShortcutBuilder().setShortcutType(KeyUtil.SHORTCUT_FEEDS).build(),
                ShortcutUtil.ShortcutBuilder().setShortcutType(KeyUtil.SHORTCUT_TRENDING).build(),
            )
        }
    }

    companion object {
        private const val KEY_PENDING_AUTH_REDIRECT = "login.pending_auth_redirect"
        private const val KEY_SUBMITTED_AUTH_REDIRECT = "login.submitted_auth_redirect"
        private const val KEY_SUCCESS_DELIVERED = "login.success_delivered"

        /** Shortcut extras must use PersistableBundle-safe identity values rather than Parcelable models. */
        @VisibleForTesting
        internal fun userShortcutBundle(user: User?, mediaType: String?): Bundle = Bundle().apply {
            mediaType?.let { putString(KeyUtil.arg_mediaType, it) }
            user?.let {
                putLong(KeyUtil.arg_id, it.id)
                it.name?.let { name -> putString(KeyUtil.arg_userName, name) }
            }
        }
    }
}
