@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Instrumentation
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.TimeoutException

/** Waits until the target app's focused popup or dialog exposes the expected text. */
@Suppress("DEPRECATION")
internal fun Instrumentation.waitForFocusedWindowContainingText(
    text: String,
    windowType: Int,
    timeoutMillis: Long,
) {
    fun containsText(node: AccessibilityNodeInfo): Boolean {
        if (
            node.text?.contains(text, ignoreCase = true) == true ||
            node.contentDescription?.contains(text, ignoreCase = true) == true
        ) {
            return true
        }
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            try {
                if (containsText(child)) return true
            } finally {
                child.recycle()
            }
        }
        return false
    }

    val automation = uiAutomation
    val serviceInfo = checkNotNull(automation.serviceInfo)
    val originalFlags = serviceInfo.flags
    serviceInfo.flags =
        originalFlags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
    automation.setServiceInfo(serviceInfo)

    try {
        val targetPackage = targetContext.packageName
        val deadline = SystemClock.uptimeMillis() + timeoutMillis
        val observedWindows = linkedSetOf<String>()
        var lastWindowCount = 0

        while (SystemClock.uptimeMillis() < deadline) {
            var matchingWindowFound = false
            val windows = automation.windows
            lastWindowCount = windows.size
            for (window in windows) {
                try {
                    val observedType = window.type
                    val isFocused = window.isFocused
                    val root = window.root
                    if (root == null) {
                        observedWindows += "type=$observedType, focused=$isFocused, root=null"
                        continue
                    }
                    try {
                        val packageName = root.packageName?.toString()
                        val eligible = isFocused &&
                            observedType == windowType &&
                            packageName == targetPackage
                        // Compose virtual nodes do not implement the text-search provider hook.
                        val matchesText = eligible && containsText(root)
                        observedWindows +=
                            "type=$observedType, focused=$isFocused, package=$packageName, eligible=$eligible, matchesText=$matchesText"
                        if (matchesText) matchingWindowFound = true
                    } finally {
                        root.recycle()
                    }
                } finally {
                    window.recycle()
                }
            }
            if (matchingWindowFound) return

            try {
                automation.waitForIdle(100L, 250L)
            } catch (_: TimeoutException) {
                // Continue checking until the focus deadline.
            }
        }

        throw AssertionError(
            "No focused window of type $windowType in $targetPackage showed '$text'; " +
                "flags=${serviceInfo.flags}, lastWindowCount=$lastWindowCount, " +
                "observed windows: ${observedWindows.joinToString()}",
        )
    } finally {
        serviceInfo.flags = originalFlags
        automation.setServiceInfo(serviceInfo)
    }
}
