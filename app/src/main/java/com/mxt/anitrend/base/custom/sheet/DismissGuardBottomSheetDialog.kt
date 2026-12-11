package com.mxt.anitrend.base.custom.sheet

import android.content.Context
import androidx.annotation.StyleRes
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Routes native cancellation to the owner before Material removes the window.
 * After its draft or pending-operation guard allows exit, the owner calls dismiss().
 */
internal class DismissGuardBottomSheetDialog(
    context: Context,
    @StyleRes themeResId: Int,
    private val onDismissRequest: () -> Unit,
) : BottomSheetDialog(context, themeResId) {
    override fun cancel() {
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
        onDismissRequest()
    }
}
