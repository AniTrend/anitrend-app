package com.mxt.anitrend.navigation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment

/**
 * Keeps the initial Fragment transaction below all user-facing drawer stacks.
 * FragmentNavigator cannot save its initial Fragment; real roots must therefore
 * be later transactions so their full state and descendants can be restored.
 */
class NavigationAnchorFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = View(inflater.context).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}
