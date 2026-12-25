@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.view.fragment.list

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.util.KeyUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MangaFragmentArgumentRestoreTest {
    @Test
    fun recentSectionSortIsNotRetainedWhenRestoredIntoMangaList() {
        val listArguments = restoredMangaListArguments(ingressSort = null)

        assertFalse(listArguments.containsKey(KeyUtil.arg_sort))
    }

    @Test
    fun genuineIngressSortRemainsWhenRestoredIntoMangaList() {
        val ingressSort = KeyUtil.POPULARITY + KeyUtil.DESC

        val listArguments = restoredMangaListArguments(ingressSort)

        assertEquals(ingressSort, listArguments.getString(KeyUtil.arg_sort))
    }

    private fun restoredMangaListArguments(ingressSort: String?): Bundle {
        val originalIngress = Bundle().apply {
            ingressSort?.let { putString(KeyUtil.arg_sort, it) }
        }
        val recentSectionArguments = mangaSectionArguments(
            incomingArguments = originalIngress,
            sectionSort = KeyUtil.ID + KeyUtil.DESC,
            filterEnabled = false,
        )
        assertEquals(KeyUtil.ID + KeyUtil.DESC, recentSectionArguments.getString(KeyUtil.arg_sort))
        val savedState = Bundle()
        saveMangaIncomingArguments(savedState, originalIngress)
        val restoredIngress = resolveMangaIncomingArguments(recentSectionArguments, savedState)

        return mangaSectionArguments(
            incomingArguments = restoredIngress,
            sectionSort = null,
            filterEnabled = true,
        )
    }
}
