package com.mxt.anitrend.ui.preferences

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.mxt.anitrend.ui.dialog.fragmentActivity
import com.mxt.anitrend.viewmodel.MainViewModel
import com.mxt.anitrend.viewmodel.UiPreferences
import org.koin.androidx.viewmodel.ext.android.getViewModel

/** Runtime-root observation only. Isolated content and previews receive immutable values. */
@Composable
internal fun observedUiPreferences(): UiPreferences {
    val context = LocalContext.current
    val activity = remember(context) { context.fragmentActivity() }
    val model = remember(activity) { activity.getViewModel<MainViewModel>() }
    val preferences by model.uiPreferences.collectAsStateWithLifecycle()
    return preferences
}

/** Register once in onCreate so the applied preference survives navigation view recreation. */
internal fun Fragment.observeAdultContentChanges(onChanged: () -> Unit) {
    val model = requireActivity().getViewModel<MainViewModel>()
    var lastAllowed = model.uiPreferences.value.displayAdultContent
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            model.uiPreferences.map { it.displayAdultContent }.distinctUntilChanged().collect { allowed ->
                if (allowed != lastAllowed) {
                    lastAllowed = allowed
                    onChanged()
                }
            }
        }
    }
}
