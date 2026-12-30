package com.mxt.anitrend.ui

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.View
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.asCoroutineDispatcher
import androidx.annotation.RequiresApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.mxt.anitrend.R
import com.mxt.anitrend.extension.logFile
import com.mxt.anitrend.model.entity.log.LogFilter
import com.mxt.anitrend.ui.logging.LOG_ENTRY_LIST_TAG
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.detail.LoggingFragment
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.mxt.anitrend.viewmodel.LoggingViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.ConcurrentHashMap
import org.koin.core.context.GlobalContext
import org.koin.core.qualifier.named

@RunWith(AndroidJUnit4::class)
@LargeTest
class LoggingFragmentTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    /** Messages written by [setUp]'s fixture text; keep in sync with it. */
    private val fixtureMessages = listOf(
        "first error",
        "first warning",
        "first info",
        "first debug",
        "first verbose",
        "second error",
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // setAuthenticated() also marks settings updated, suppressing the changelog
        // destination push (checkUpdatedVersion) over the destination under test.
        TestSessionUtil.setAuthenticated(context, authenticated = true)
        val logFile = context.logFile()
        logFile.parentFile?.mkdirs()
        logFile.writeText(
            """
            07-19 09:15:30:100 E/ExceptionCrashHandler(2) : first error
            07-19 09:15:30:200 W/chromium(4596) : first warning
            07-19 09:15:30:300 I/[Koin](2) : first info
            07-19 09:15:30:400 D/WM-Schedulers(4573) : first debug
            07-19 09:15:30:500 V/[Koin](4573) : first verbose
            07-19 09:15:30:600 E/ExceptionCrashHandler(2) : second error
            """.trimIndent(),
        )
    }

    @Test
    fun activityLaunches_withComposableAndParsedEntries() {
        launchLogging { scenario ->
            waitForLogLoad(scenario)
            // The log file is the live application log, so startup lines may append
            // after the fixture; assert one rendered row per fixture line.
            fixtureMessages.forEach(::assertEntryRenderedOnce)
        }
    }

    @Test
    fun selectingErrorFilter_narrowsDisplayToErrorEntriesOnly() {
        launchLogging { scenario ->
            waitForLogLoad(scenario)
            setFilter(scenario, LogFilter.Error)
            assertEntryRenderedOnce("first error")
            assertEntryRenderedOnce("second error")
            assertEntryAbsent("first warning")
            assertEntryAbsent("first info")
            assertEntryAbsent("first debug")
            assertEntryAbsent("first verbose")
        }
    }

    @Test
    fun selectingWarningFilter_narrowsDisplayToWarningEntriesOnly() {
        launchLogging { scenario ->
            waitForLogLoad(scenario)
            setFilter(scenario, LogFilter.Warning)
            assertEntryRenderedOnce("first warning")
            assertEntryAbsent("first error")
            assertEntryAbsent("second error")
            assertEntryAbsent("first info")
            assertEntryAbsent("first debug")
            assertEntryAbsent("first verbose")
        }
    }

    @Test
    fun selectingDebugFilter_includesDebugAndVerboseEntries() {
        launchLogging { scenario ->
            waitForLogLoad(scenario)
            setFilter(scenario, LogFilter.Debug)
            assertEntryRenderedOnce("first debug")
            assertEntryRenderedOnce("first verbose")
            assertEntryAbsent("first error")
            assertEntryAbsent("second error")
            assertEntryAbsent("first warning")
            assertEntryAbsent("first info")
        }
    }

    @Test
    fun selectingInfoFilter_narrowsToInfoOnly() {
        launchLogging { scenario ->
            waitForLogLoad(scenario)
            setFilter(scenario, LogFilter.Info)
            assertEntryRenderedOnce("first info")
            assertEntryAbsent("first error")
            assertEntryAbsent("second error")
            assertEntryAbsent("first warning")
            assertEntryAbsent("first debug")
            assertEntryAbsent("first verbose")
        }
    }

    @Test
    fun filterChipsDriveTheVisibleEntrySet() {
        launchLogging {
            waitForLogLoad(it)
            val context = ApplicationProvider.getApplicationContext<Context>()
            composeRule.onNodeWithText(context.getString(R.string.log_filter_all))
                .assertIsDisplayed()
                .performClick()
            composeRule.onNodeWithText(context.getString(R.string.log_filter_error))
                .assertIsDisplayed()
                .performClick()
            assertEntryRenderedOnce("first error")
            assertEntryAbsent("first info")
            composeRule.onNodeWithText(context.getString(R.string.log_filter_all))
                .assertIsDisplayed()
                .performClick()
            assertEntryRenderedOnce("first info")
            assertEntryRenderedOnce("first error")
        }
    }

    @Test
    fun clearLog_removesAllVisibleEntries() {
        launchLogging { scenario ->
            waitForLogLoad(scenario)
            assertEntryRenderedOnce("first error")
            scenario.onActivity { activity ->
                loggingFragment(activity).onOptionsItemSelected(menuItemStub(R.id.action_clear_log))
            }
            composeRule.waitUntil(5_000L) {
                fixtureMessages.none { message ->
                    composeRule.onAllNodesWithText(message, substring = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
            }
            fixtureMessages.forEach(::assertEntryAbsent)
        }
    }

    @Test
    fun saveBugReportOnScopedStorage_preservesSourceLogBytesInDownloads() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val existingReports = ownBugReportArtifacts(context)
        assumeTrue("Refusing to overwrite an existing test report", existingReports.isEmpty())

        try {
            launchLogging { scenario ->
                waitForLogLoad(scenario)
                val expectedLog = context.logFile().readBytes()

                scenario.onActivity { activity ->
                    loggingFragment(activity).onOptionsItemSelected(menuItemStub(R.id.action_save_log))
                }

                val successMessage = context.getString(R.string.bug_report_saved)
                composeRule.waitUntil(10_000L) {
                    composeRule.onAllNodesWithText(successMessage, substring = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }

                val savedLog = ownBugReportUris(context).singleOrNull()?.let { reportUri ->
                    context.contentResolver.openInputStream(reportUri)?.use { it.readBytes() }
                }

                assertTrue("The report should exist in Downloads", savedLog != null)
                val reportBytes = requireNotNull(savedLog)
                assertTrue(
                    "The exported report should preserve the source log bytes",
                    reportBytes.size >= expectedLog.size &&
                        expectedLog.indices.all { expectedLog[it] == reportBytes[it] },
                )
            }
        } finally {
            ownBugReportArtifacts(context)
                .filterNot(existingReports::contains)
                .forEach { context.contentResolver.delete(it, null, null) }
        }
    }

    @Test
    fun failedBugReportSave_showsRetryableFeedback_andPreservesExistingReport() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val existingReports = ownBugReportArtifacts(context)
        assumeTrue("Refusing to overwrite an existing test report", existingReports.isEmpty())
        val koin = GlobalContext.get()
        val originalLogFile = koin.get<File>(named("logFile"))
        val failureDirectory = File(context.cacheDir, "logging-export-failure-${System.nanoTime()}")
        assertTrue("The isolated failure directory should be created", failureDirectory.mkdir())
        val resolver = context.contentResolver
        var existingReportUri: Uri? = null

        try {
            val existingReportBytes = "previous published report".toByteArray(Charsets.UTF_8)
            existingReportUri = resolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "AniTrend Logcat.txt")
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                },
            )
            assertTrue("The previous report should be inserted", existingReportUri != null)
            resolver.openOutputStream(requireNotNull(existingReportUri), "wt")!!.use {
                it.write(existingReportBytes)
            }
            assertTrue(
                "The previous report should be published",
                resolver.update(
                    requireNotNull(existingReportUri),
                    ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                    null,
                    null,
                ) > 0,
            )
            assertTrue(
                "The seeded row should use the requested report name",
                ownBugReportUris(context).contains(requireNotNull(existingReportUri)),
            )

            val sourceDirectory = File(failureDirectory, "log-source")
            assertTrue("The isolated failure source should be a directory", sourceDirectory.mkdir())
            koin.declare(sourceDirectory, named("logFile"))

            launchLogging { scenario ->
                scenario.onActivity { activity ->
                    loggingFragment(activity).onOptionsItemSelected(menuItemStub(R.id.action_save_log))
                }

                val failureMessage = context.getString(R.string.error_logging_save_report)
                composeRule.waitUntil(10_000L) {
                    composeRule.onAllNodesWithText(failureMessage, substring = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText(failureMessage, substring = true).assertIsDisplayed()
            }

            val savedBytes = resolver.openInputStream(requireNotNull(existingReportUri))?.use { it.readBytes() }
            assertTrue(
                "A failed replacement should preserve the previous published bytes",
                savedBytes != null && existingReportBytes.contentEquals(savedBytes),
            )
        } finally {
            koin.declare(originalLogFile, named("logFile"))
            existingReportUri?.let { resolver.delete(it, null, null) }
            ownBugReportArtifacts(context).forEach { resolver.delete(it, null, null) }
            failureDirectory.deleteRecursively()
        }
    }

    @Test
    fun concurrentBugReportSaves_serializeLookupAndReplacement() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storageDirectory = File(context.cacheDir, "media-store-concurrency-${System.nanoTime()}")
        assertTrue("The isolated provider directory should be created", storageDirectory.mkdir())
        val sourceFile = File(storageDirectory, "source.log")
        val expectedBytes = "serialized export fixture".toByteArray(Charsets.UTF_8)
        val firstLookupEntered = CountDownLatch(1)
        val releaseFirstLookup = CountDownLatch(1)
        val ioDispatcher = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
        val downloadsUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val provider = DownloadsTestProvider(
            ownerPackageName = context.packageName,
            storageDirectory = storageDirectory,
            firstLookupEntered = firstLookupEntered,
            releaseFirstLookup = releaseFirstLookup,
        )
        val resolver = wrapDownloadsProvider(context, downloadsUri, provider)

        try {
            sourceFile.writeBytes(expectedBytes)
            val viewModel = LoggingViewModel(
                logFileProvider = { sourceFile },
                metadataProvider = { "" },
                ioDispatcher = ioDispatcher,
            )
            val firstSave = async(start = CoroutineStart.UNDISPATCHED) {
                viewModel.saveToDownloads(resolver)
            }
            var secondSave: Deferred<Result<Unit>>? = null
            try {
                assertTrue(
                    "The first report lookup should reach the snapshot barrier",
                    firstLookupEntered.await(10, TimeUnit.SECONDS),
                )
                secondSave = async(start = CoroutineStart.UNDISPATCHED) {
                    viewModel.saveToDownloads(resolver)
                }
                async(ioDispatcher) { Unit }.await()
                assertTrue(
                    "The second save must wait for the first transaction before querying",
                    provider.reportLookupCount() == 1,
                )

                releaseFirstLookup.countDown()
                val results = awaitAll(firstSave, requireNotNull(secondSave))
                assertTrue("Both serialized saves should succeed", results.all { it.isSuccess })
                assertTrue("Both saves should perform a report lookup", provider.reportLookupCount() == 2)
                assertTrue("Repeated saves should leave one row", provider.reportCount() == 1)
                assertTrue(
                    "The surviving row should use the requested basename",
                    provider.reportNames() == listOf("AniTrend Logcat.txt"),
                )
                assertTrue(
                    "The published row should contain the source bytes",
                    expectedBytes.contentEquals(provider.reportBytesForName("AniTrend Logcat.txt")),
                )
            } finally {
                releaseFirstLookup.countDown()
                runCatching { firstSave.await() }
                secondSave?.let { runCatching { it.await() } }
            }
        } finally {
            releaseFirstLookup.countDown()
            ioDispatcher.close()
            storageDirectory.deleteRecursively()
        }
    }

    @Test
    fun failedMediaStoreWrite_keepsPreviousReportBytes() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storageDirectory = File(context.cacheDir, "media-store-write-failure-${System.nanoTime()}")
        assertTrue("The isolated provider directory should be created", storageDirectory.mkdir())
        val sourceFile = File(storageDirectory, "source.log")
        val writeFailureFile = File(storageDirectory, "read-only-output.txt")
        val previousBytes = "previous published report".toByteArray(Charsets.UTF_8)
        val downloadsUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val provider = DownloadsTestProvider(
            ownerPackageName = context.packageName,
            storageDirectory = storageDirectory,
            writeFailureFile = writeFailureFile,
        )
        val resolver = wrapDownloadsProvider(context, downloadsUri, provider)
        val previousUri = provider.seedReport(
            downloadsUri = downloadsUri,
            displayName = "AniTrend Logcat.txt",
            relativePath = "${Environment.DIRECTORY_DOWNLOADS}/",
            content = previousBytes,
        )

        try {
            sourceFile.writeText("replacement report content")
            writeFailureFile.writeText("read-only output fixture")
            val viewModel = LoggingViewModel(
                logFileProvider = { sourceFile },
                metadataProvider = { "" },
            )
            val result = runBlocking { viewModel.saveToDownloads(resolver) }

            assertTrue("A destination write failure should be returned", result.isFailure)
            assertTrue(
                "A failed replacement must preserve the previous published bytes",
                previousBytes.contentEquals(requireNotNull(provider.reportBytes(previousUri))),
            )
            assertTrue("The incomplete staged row should be removed", provider.reportCount() == 1)
        } finally {
            storageDirectory.deleteRecursively()
        }
    }

    @Test
    fun failedStagingCleanup_restoresPreviousBasenameWhenStagingNameIsUnique() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storageDirectory = File(context.cacheDir, "media-store-unique-stage-${System.nanoTime()}")
        assertTrue("The isolated provider directory should be created", storageDirectory.mkdir())
        val sourceFile = File(storageDirectory, "source.log")
        val previousBytes = "previous published report".toByteArray(Charsets.UTF_8)
        val downloadsUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val provider = DownloadsTestProvider(
            ownerPackageName = context.packageName,
            storageDirectory = storageDirectory,
            failStagingPublication = true,
            failStagingDelete = true,
        )
        val resolver = wrapDownloadsProvider(context, downloadsUri, provider)
        val previousUri = provider.seedReport(
            downloadsUri,
            "AniTrend Logcat.txt",
            "${Environment.DIRECTORY_DOWNLOADS}/",
            previousBytes,
        )

        try {
            sourceFile.writeText("replacement report content")
            val viewModel = LoggingViewModel(
                logFileProvider = { sourceFile },
                metadataProvider = { "" },
            )
            val result = runBlocking { viewModel.saveToDownloads(resolver) }

            assertTrue("A failed staging publication should be reported", result.isFailure)
            assertTrue(
                "A unique staging name should allow restoration of the previous basename",
                provider.reportName(previousUri) == "AniTrend Logcat.txt",
            )
            assertTrue(
                "The previous report bytes should remain valid",
                previousBytes.contentEquals(requireNotNull(provider.reportBytes(previousUri))),
            )
            assertTrue("The undeleted staging row should remain pending", provider.pendingReportCount() == 1)
        } finally {
            storageDirectory.deleteRecursively()
        }
    }

    @Test
    fun failedStagingCleanup_doesNotRestoreNameWhenStagingRowOccupiesIt() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storageDirectory = File(context.cacheDir, "media-store-occupied-stage-${System.nanoTime()}")
        assertTrue("The isolated provider directory should be created", storageDirectory.mkdir())
        val sourceFile = File(storageDirectory, "source.log")
        val previousBytes = "previous published report".toByteArray(Charsets.UTF_8)
        val downloadsUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val provider = DownloadsTestProvider(
            ownerPackageName = context.packageName,
            storageDirectory = storageDirectory,
            failStagingPublication = true,
            failStagingDelete = true,
            renameStagingBeforeFailedPublication = true,
        )
        val resolver = wrapDownloadsProvider(context, downloadsUri, provider)
        val previousUri = provider.seedReport(
            downloadsUri,
            "AniTrend Logcat.txt",
            "${Environment.DIRECTORY_DOWNLOADS}/",
            previousBytes,
        )

        try {
            sourceFile.writeText("replacement report content")
            val viewModel = LoggingViewModel(
                logFileProvider = { sourceFile },
                metadataProvider = { "" },
            )
            val result = runBlocking { viewModel.saveToDownloads(resolver) }

            assertTrue("A failed staging publication should be reported", result.isFailure)
            assertTrue(
                "The prior report should remain published under its backup name",
                requireNotNull(provider.reportName(previousUri)).startsWith("AniTrend Logcat.txt.backup-"),
            )
            assertTrue(
                "The occupied requested basename must not be claimed by the old row",
                provider.reportNames().contains("AniTrend Logcat.txt"),
            )
            assertTrue(
                "The previous report bytes should remain valid",
                previousBytes.contentEquals(requireNotNull(provider.reportBytes(previousUri))),
            )
            assertTrue("The still-pending staging row should not be deleted", provider.pendingReportCount() == 1)
        } finally {
            storageDirectory.deleteRecursively()
        }
    }

    /**
     * The log file is the live application log, so tests assert the fixture's own
     * entries instead of row totals. Messages match by substring because the parser
     * accumulates non-header lines (such as appended stack traces) onto the
     * preceding entry's message. The lazy list is scrolled before visibility checks.
     */
    private fun assertEntryRenderedOnce(message: String) {
        composeRule.onNodeWithTag(LOG_ENTRY_LIST_TAG)
            .performScrollToNode(hasText(message, substring = true))
        composeRule.onAllNodesWithText(message, substring = true).assertCountEquals(1)
        composeRule.onNodeWithText(message, substring = true).assertIsDisplayed()
    }

    private fun assertEntryAbsent(message: String) {
        composeRule.onAllNodesWithText(message, substring = true).assertCountEquals(0)
    }

    private fun setFilter(
        scenario: ActivityScenario<MainActivity>,
        filter: LogFilter,
    ) {
        scenario.onActivity { activity ->
            loggingFragment(activity).loggingViewModel.setFilter(filter)
        }
        composeRule.waitForIdle()
    }

    private fun launchLogging(block: (ActivityScenario<MainActivity>) -> Unit) {
        // Launch MainActivity directly: the launcher intent opens SplashActivity,
        // which finishes itself after routing, leaving ActivityScenario's tracked
        // activity destroyed ("Cannot run onActivity").
        val intent = Intent(
            ApplicationProvider.getApplicationContext<Context>(),
            MainActivity::class.java,
        ).putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_LOGGING)
        ActivityScenario.launch<MainActivity>(intent).use(block)
    }

    private fun waitForLogLoad(scenario: ActivityScenario<MainActivity>) {
        val deadline = System.currentTimeMillis() + 10_000L
        var complete = false
        while (!complete && System.currentTimeMillis() < deadline) {
            scenario.onActivity { activity ->
                complete = runCatching {
                    loggingFragment(activity).loggingViewModel.isLogLoadComplete
                }.getOrDefault(false)
            }
            if (!complete) Thread.sleep(100)
        }
        assertTrue("Log load should complete", complete)
    }

    private fun loggingFragment(activity: MainActivity): LoggingFragment {
        val fragmentManager = activity.supportFragmentManager
        val navHost = fragmentManager.primaryNavigationFragment as NavHostFragment
        val current = navHost.childFragmentManager.primaryNavigationFragment
        assertTrue("Logging destination should be current", current is LoggingFragment)
        return current as LoggingFragment
    }

    private fun menuItemStub(id: Int): android.view.MenuItem = object : android.view.MenuItem {
        override fun getItemId(): Int = id
        override fun getGroupId(): Int = 0
        override fun getOrder(): Int = 0
        override fun setTitle(p0: CharSequence?): android.view.MenuItem = this
        override fun setTitle(p0: Int): android.view.MenuItem = this
        override fun getTitle(): CharSequence? = null
        override fun setTitleCondensed(p0: CharSequence?): android.view.MenuItem = this
        override fun getTitleCondensed(): CharSequence? = null
        override fun setIcon(p0: android.graphics.drawable.Drawable?): android.view.MenuItem = this
        override fun setIcon(p0: Int): android.view.MenuItem = this
        override fun getIcon(): android.graphics.drawable.Drawable? = null
        override fun setIntent(p0: android.content.Intent?): android.view.MenuItem = this
        override fun getIntent(): android.content.Intent? = null
        override fun setShortcut(p0: Char, p1: Char): android.view.MenuItem = this
        override fun setAlphabeticShortcut(p0: Char): android.view.MenuItem = this
        override fun setAlphabeticShortcut(p0: Char, p1: Int): android.view.MenuItem = this
        override fun getAlphabeticShortcut(): Char = ' '
        override fun setNumericShortcut(p0: Char): android.view.MenuItem = this
        override fun setNumericShortcut(p0: Char, p1: Int): android.view.MenuItem = this
        override fun getNumericShortcut(): Char = ' '
        override fun setShowAsAction(p0: Int) = Unit
        override fun setShowAsActionFlags(p0: Int): android.view.MenuItem = this
        override fun setActionView(p0: View?): android.view.MenuItem = this
        override fun setActionView(p0: Int): android.view.MenuItem = this
        override fun getActionView(): View? = null
        override fun setActionProvider(p0: android.view.ActionProvider?): android.view.MenuItem = this
        override fun getActionProvider(): android.view.ActionProvider? = null
        override fun expandActionView(): Boolean = false
        override fun collapseActionView(): Boolean = false
        override fun isActionViewExpanded(): Boolean = false
        override fun setOnActionExpandListener(p0: android.view.MenuItem.OnActionExpandListener?): android.view.MenuItem = this
        override fun setCheckable(p0: Boolean): android.view.MenuItem = this
        override fun isCheckable(): Boolean = false
        override fun setChecked(p0: Boolean): android.view.MenuItem = this
        override fun isChecked(): Boolean = false
        override fun setVisible(p0: Boolean): android.view.MenuItem = this
        override fun isVisible(): Boolean = true
        override fun setEnabled(p0: Boolean): android.view.MenuItem = this
        override fun isEnabled(): Boolean = true
        override fun hasSubMenu(): Boolean = false
        override fun getSubMenu(): android.view.SubMenu? = null
        override fun getMenuInfo(): android.view.ContextMenu.ContextMenuInfo? = null
        override fun setOnMenuItemClickListener(p0: android.view.MenuItem.OnMenuItemClickListener?): android.view.MenuItem = this
    }
    private fun ownBugReportUris(context: Context): List<Uri> {
        val downloadsUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val reportUris = mutableListOf<Uri>()
        context.contentResolver.query(
            downloadsUri,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND " +
                "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?",
            arrayOf(
                "AniTrend Logcat.txt",
                "${Environment.DIRECTORY_DOWNLOADS}/",
                context.packageName,
            ),
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                reportUris += ContentUris.withAppendedId(downloadsUri, cursor.getLong(0))
            }
        }
        return reportUris
    }
    private fun ownBugReportArtifacts(context: Context): List<Uri> {
        val downloadsUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val reportUris = mutableListOf<Uri>()
        context.contentResolver.query(
            downloadsUri,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND " +
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND " +
                "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?",
            arrayOf(
                "AniTrend Logcat.txt%",
                "${Environment.DIRECTORY_DOWNLOADS}/",
                context.packageName,
            ),
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                reportUris += ContentUris.withAppendedId(downloadsUri, cursor.getLong(0))
            }
        }
        return reportUris
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun wrapDownloadsProvider(
        context: Context,
        downloadsUri: Uri,
        provider: DownloadsTestProvider,
    ): ContentResolver {
        val providerInfo = ProviderInfo().apply {
            authority = requireNotNull(downloadsUri.authority)
            packageName = context.packageName
            applicationInfo = context.applicationInfo
        }
        provider.attachInfo(context, providerInfo)
        return ContentResolver.wrap(provider)
    }

    private class DownloadsTestProvider(
        private val ownerPackageName: String,
        private val storageDirectory: File,
        private val writeFailureFile: File? = null,
        private val failStagingPublication: Boolean = false,
        private val failStagingDelete: Boolean = false,
        private val renameStagingBeforeFailedPublication: Boolean = false,
        private val firstLookupEntered: CountDownLatch? = null,
        private val releaseFirstLookup: CountDownLatch? = null,
    ) : ContentProvider() {
        private data class Report(
            val id: Long,
            var displayName: String,
            val mimeType: String,
            var relativePath: String,
            val ownerPackageName: String,
            var isPending: Int,
            val backingFile: File,
            val isStaging: Boolean,
        )

        private val reports = ConcurrentHashMap<Long, Report>()
        private val nextId = AtomicLong(1L)
        private val collectionLookupCount = AtomicInteger()

        fun seedReport(
            downloadsUri: Uri,
            displayName: String,
            relativePath: String,
            content: ByteArray,
        ): Uri {
            val id = nextId.getAndIncrement()
            val backingFile = File(storageDirectory, "report-$id.txt").apply {
                writeBytes(content)
            }
            reports[id] = Report(
                id = id,
                displayName = displayName,
                mimeType = "text/plain",
                relativePath = relativePath,
                ownerPackageName = ownerPackageName,
                isPending = 0,
                backingFile = backingFile,
                isStaging = false,
            )
            return ContentUris.withAppendedId(downloadsUri, id)
        }

        fun reportBytes(uri: Uri): ByteArray? = reportFor(uri)?.backingFile?.readBytes()

        fun reportBytesForName(name: String): ByteArray? = reports.values.singleOrNull { it.displayName == name }?.backingFile?.readBytes()

        fun reportNames(): List<String> = reports.values.map { it.displayName }.sorted()

        fun reportCount(): Int = reports.size
        fun reportName(uri: Uri): String? = reportFor(uri)?.displayName

        fun pendingReportCount(): Int = reports.values.count { it.isPending != 0 }

        fun reportLookupCount(): Int = collectionLookupCount.get()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val columns = projection?.map { it }?.toTypedArray() ?: arrayOf(MediaStore.MediaColumns._ID)
            val cursor = MatrixCursor(columns)
            val rowId = uri.lastPathSegment?.toLongOrNull()
            val args = selectionArgs.orEmpty()
            val matchingReports = if (rowId != null) {
                reports[rowId]?.let(::listOf).orEmpty()
            } else if (args.size >= 3) {
                reports.values.filter {
                    it.displayName == args[0] &&
                        it.relativePath == args[1] &&
                        it.ownerPackageName == args[2]
                }
            } else {
                reports.values.toList()
            }

            if (rowId == null && args.size >= 3) {
                if (collectionLookupCount.incrementAndGet() == 1) {
                    firstLookupEntered?.countDown()
                    releaseFirstLookup?.await()
                }
            }

            matchingReports.forEach { report ->
                val rowValues: Array<Any?> = arrayOfNulls(columns.size)
                columns.forEachIndexed { index, column ->
                    rowValues[index] = when (column) {
                        MediaStore.MediaColumns._ID -> report.id
                        MediaStore.MediaColumns.DISPLAY_NAME -> report.displayName
                        MediaStore.MediaColumns.MIME_TYPE -> report.mimeType
                        MediaStore.MediaColumns.RELATIVE_PATH -> report.relativePath
                        MediaStore.MediaColumns.OWNER_PACKAGE_NAME -> report.ownerPackageName
                        MediaStore.MediaColumns.IS_PENDING -> report.isPending
                        else -> null
                    }
                }
                cursor.addRow(rowValues)
            }
            return cursor
        }

        override fun getType(uri: Uri): String? = reportFor(uri)?.mimeType

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val reportValues = requireNotNull(values)
            val id = nextId.getAndIncrement()
            val relativePath = requireNotNull(reportValues.getAsString(MediaStore.MediaColumns.RELATIVE_PATH))
                .let { if (it.endsWith('/')) it else "$it/" }
            val displayName = requireNotNull(reportValues.getAsString(MediaStore.MediaColumns.DISPLAY_NAME))
            val backingFile = File(storageDirectory, "report-$id.txt").apply {
                writeBytes(byteArrayOf())
            }
            reports[id] = Report(
                id = id,
                displayName = displayName,
                mimeType = reportValues.getAsString(MediaStore.MediaColumns.MIME_TYPE).orEmpty(),
                relativePath = relativePath,
                ownerPackageName = ownerPackageName,
                isPending = reportValues.getAsInteger(MediaStore.MediaColumns.IS_PENDING) ?: 0,
                backingFile = backingFile,
                isStaging = displayName.startsWith("AniTrend Logcat.txt.pending-"),
            )
            return ContentUris.withAppendedId(uri, id)
        }

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            val report = reportFor(uri) ?: return 0
            val updates = requireNotNull(values)
            val nextDisplayName = updates.getAsString(MediaStore.MediaColumns.DISPLAY_NAME)
            val nextIsPending = updates.getAsInteger(MediaStore.MediaColumns.IS_PENDING)
            if (
                failStagingPublication &&
                report.isStaging &&
                nextDisplayName == "AniTrend Logcat.txt" &&
                nextIsPending == 0
            ) {
                if (renameStagingBeforeFailedPublication) {
                    report.displayName = nextDisplayName
                }
                return 0
            }
            nextDisplayName?.let { report.displayName = it }
            updates.getAsString(MediaStore.MediaColumns.RELATIVE_PATH)?.let {
                report.relativePath = if (it.endsWith('/')) it else "$it/"
            }
            nextIsPending?.let { report.isPending = it }
            return 1
        }

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            val id = uri.lastPathSegment?.toLongOrNull() ?: return 0
            val report = reports[id] ?: return 0
            if (failStagingDelete && report.isStaging) return 0
            reports.remove(id)
            report.backingFile.delete()
            return 1
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val report = reportFor(uri) ?: throw FileNotFoundException()
            if (!mode.contains('w')) {
                return ParcelFileDescriptor.open(report.backingFile, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            if (writeFailureFile != null) {
                if (report.displayName == "AniTrend Logcat.txt") {
                    report.backingFile.writeBytes(byteArrayOf())
                }
                return ParcelFileDescriptor.open(writeFailureFile, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            return ParcelFileDescriptor.open(
                report.backingFile,
                ParcelFileDescriptor.MODE_WRITE_ONLY or
                    ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_TRUNCATE,
            )
        }

        private fun reportFor(uri: Uri): Report? = uri.lastPathSegment?.toLongOrNull()?.let(reports::get)
    }
}
