package com.mxt.anitrend.viewmodel

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.BuildConfig
import com.mxt.anitrend.model.entity.log.LogEntry
import com.mxt.anitrend.model.entity.log.LogFilter
import com.mxt.anitrend.model.entity.log.LogParser
import com.mxt.anitrend.model.entity.log.LogUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileWriter
import java.io.IOException
import java.util.UUID

/**
 * Produces a formatted metadata block describing the device, build, and app
 * context for support sharing.
 */
typealias MetadataProvider = () -> String

/**
 * Owns loading, parsing, filtering, clearing, and share-file building for the
 * local persisted application log.
 */
class LoggingViewModel(
    private val logFileProvider: () -> File,
    private val metadataProvider: MetadataProvider,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow<LogUiState>(LogUiState.Loading)
    val state: StateFlow<LogUiState> = _state.asStateFlow()

    @VisibleForTesting
    @Volatile
    internal var isLogLoadComplete = false

    /** All parsed entries (unfiltered) cached after the most recent load. */
    private var masterEntries: List<LogEntry> = emptyList()

    /** The currently active filter; drives re-filtering after load or filter change. */
    private var currentFilter: LogFilter = LogFilter.All

    /** Serializes Downloads lookup, replacement, and publication across repeated Save actions. */
    private val downloadsSaveMutex = Mutex()

    /**
     * Reads the persisted log file, parses it, applies the current filter, and
     * emits [LogUiState.Success] or [LogUiState.Error].
     */
    fun load() {
        viewModelScope.launch {
            _state.value = LogUiState.Loading
            isLogLoadComplete = false

            runCatching {
                withContext(ioDispatcher) {
                    logFileProvider()
                        .inputStream()
                        .use { inputStream ->
                            LogParser.parse(inputStream)
                        }
                }
            }.onSuccess { entries ->
                masterEntries = entries
                _state.value = LogUiState.Success(
                    entries = applyFilter(entries, currentFilter),
                    filter = currentFilter,
                )
                isLogLoadComplete = true
            }.onFailure { throwable ->
                Timber.e(throwable)
                _state.value = LogUiState.Error(
                    message = throwable.message ?: "Failed to load log file",
                )
            }
        }
    }

    /**
     * Updates the active filter and re-emits the filtered entries.
     */
    fun setFilter(filter: LogFilter) {
        currentFilter = filter
        val currentState = _state.value
        if (currentState is LogUiState.Success) {
            _state.value = currentState.copy(
                entries = applyFilter(masterEntries, filter),
                filter = filter,
            )
        }
    }

    /**
     * Truncates the persisted log file and clears the in-memory entries.
     */
    fun clear() {
        viewModelScope.launch {
            runCatching {
                withContext(ioDispatcher) {
                    FileWriter(logFileProvider()).use { writer ->
                        writer.write("")
                    }
                }
                masterEntries = emptyList()
                _state.value = LogUiState.Success(
                    entries = emptyList(),
                    filter = currentFilter,
                )
            }.onFailure {
                Timber.e(it)
                _state.value = LogUiState.Error(
                    message = it.message ?: "Failed to clear log file",
                )
            }
        }
    }

    /**
     * Builds a temporary share file by prepending support metadata as comment
     * lines, then appending the original log content.
     *
     * The temp file is written to the same directory as the log file so it is
     * covered by the existing [androidx.core.content.FileProvider] path
     * declaration. Callers should delete this file after sharing.
     *
     * @return the temp file ready for sharing
     */
    suspend fun buildShareFile(): File {
        val metadata = metadataProvider()
        val logFile = logFileProvider()
        val parentDirectory = requireNotNull(logFile.parentFile) {
            "Log file must have a parent directory"
        }
        val shareFile = File(parentDirectory, SHARE_FILE_NAME)

        return withContext(ioDispatcher) {
            shareFile.bufferedWriter().use { writer ->
                writer.write(metadata)
                if (logFile.exists()) {
                    writer.newLine()
                    logFile.forEachLine { line ->
                        writer.write(line)
                        writer.newLine()
                    }
                }
            }
            shareFile
        }
    }

    /**
     * Saves the current log to Downloads. Android 10 and newer use the
     * Downloads media collection; older Android versions retain the public
     * Downloads file copy.
     *
     * @param contentResolver resolver used for scoped-storage export
     */
    suspend fun saveToDownloads(contentResolver: ContentResolver): Result<Unit> {
        downloadsSaveMutex.lock()
        try {
            withContext(ioDispatcher) {
                val logFile = logFileProvider()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    saveToMediaStoreDownloads(contentResolver, logFile)
                } else {
                    val downloadsDir = Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS,
                    )
                    val destination = File(downloadsDir, DOWNLOADS_FILE_NAME)
                    destination.parentFile?.mkdirs()
                    logFile.copyTo(destination, overwrite = true)
                }
            }
            return Result.success(Unit)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            return Result.failure(failure)
        } finally {
            downloadsSaveMutex.unlock()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToMediaStoreDownloads(
        contentResolver: ContentResolver,
        logFile: File,
    ) {
        var previousReportUriToDelete: Uri? = null
        logFile.inputStream().use { input ->
            val downloadsCollection = MediaStore.Downloads.EXTERNAL_CONTENT_URI

            fun displayName(uri: Uri): String? {
                val cursor = contentResolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                ) ?: throw IOException("Unable to verify bug report in Downloads")
                return cursor.use { result ->
                    if (result.moveToFirst()) result.getString(0) else null
                }
            }

            val query = contentResolver.query(
                downloadsCollection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                    "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND " +
                    "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?",
                arrayOf(
                    DOWNLOADS_FILE_NAME,
                    "${Environment.DIRECTORY_DOWNLOADS}/",
                    BuildConfig.APPLICATION_ID,
                ),
                null,
            ) ?: throw IOException("Unable to inspect Downloads")
            val existingUri = query.use { cursor ->
                if (cursor.moveToFirst()) {
                    ContentUris.withAppendedId(downloadsCollection, cursor.getLong(0))
                } else {
                    null
                }
            }

            // Keep the replacement hidden under a unique name until all source bytes are written.
            val stagingName = "$DOWNLOADS_FILE_NAME.pending-${UUID.randomUUID()}"
            val stagingValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, stagingName)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val stagingUri = contentResolver.insert(downloadsCollection, stagingValues)
                ?: throw IOException("Unable to create bug report in Downloads")
            var previousRenameAttempted = false

            try {
                val outputStream = contentResolver.openOutputStream(stagingUri, "wt")
                    ?: throw IOException("Unable to open bug report in Downloads")
                outputStream.use { input.copyTo(it) }

                if (existingUri != null) {
                    // Keep the old row published under a backup name while the new row is published.
                    previousRenameAttempted = true
                    val backupName = "$DOWNLOADS_FILE_NAME.backup-${UUID.randomUUID()}"
                    val backupValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, backupName)
                    }
                    if (contentResolver.update(existingUri, backupValues, null, null) <= 0) {
                        throw IOException("Unable to preserve previous bug report")
                    }
                    if (displayName(existingUri) == DOWNLOADS_FILE_NAME) {
                        throw IOException("Unable to free the requested report filename")
                    }
                }

                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, DOWNLOADS_FILE_NAME)
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                if (contentResolver.update(stagingUri, publishValues, null, null) <= 0) {
                    throw IOException("Unable to publish bug report in Downloads")
                }
                if (displayName(stagingUri) != DOWNLOADS_FILE_NAME) {
                    throw IOException("Downloads could not preserve the requested report filename")
                }
            } catch (failure: Exception) {
                fun stagingReservesRequestedName(): Boolean = try {
                    displayName(stagingUri) == DOWNLOADS_FILE_NAME
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (inspectionFailure: Exception) {
                    failure.addSuppressed(inspectionFailure)
                    true
                }

                // Restore the old basename only when the staging row no longer reserves it.
                // Unknown provider state stays conservative so rows cannot collide.
                var stagingStillReservesRequestedName = true
                try {
                    val stagingDeleted = contentResolver.delete(stagingUri, null, null) > 0
                    if (stagingDeleted) {
                        stagingStillReservesRequestedName = false
                    } else {
                        failure.addSuppressed(IOException("Unable to remove incomplete bug report"))
                        stagingStillReservesRequestedName = stagingReservesRequestedName()
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (cleanupFailure: Exception) {
                    failure.addSuppressed(cleanupFailure)
                    stagingStillReservesRequestedName = stagingReservesRequestedName()
                }

                if (existingUri != null && previousRenameAttempted && !stagingStillReservesRequestedName) {
                    try {
                        val restoreValues = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, DOWNLOADS_FILE_NAME)
                        }
                        if (contentResolver.update(existingUri, restoreValues, null, null) <= 0) {
                            failure.addSuppressed(IOException("Unable to restore previous bug report"))
                        } else if (displayName(existingUri) != DOWNLOADS_FILE_NAME) {
                            failure.addSuppressed(IOException("Previous bug report filename was not restored"))
                        }
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (rollbackFailure: Exception) {
                        failure.addSuppressed(rollbackFailure)
                    }
                }
                throw failure
            }

            previousReportUriToDelete = existingUri
        }
        val previousReportUri = previousReportUriToDelete
        if (previousReportUri != null) {
            try {
                if (contentResolver.delete(previousReportUri, null, null) <= 0) {
                    Timber.e(IOException("Unable to remove replaced bug report backup"))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (cleanupFailure: Exception) {
                Timber.e(cleanupFailure, "Unable to remove replaced bug report backup")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        runCatching {
            val shareFile = File(
                logFileProvider().parentFile,
                SHARE_FILE_NAME,
            )
            if (shareFile.exists()) shareFile.delete()
        }
    }

    // ── private helpers ──

    private fun applyFilter(
        entries: List<LogEntry>,
        filter: LogFilter,
    ): List<LogEntry> = when (filter) {
        LogFilter.All -> entries
        LogFilter.Error -> entries.filter { it.level == LogEntry.Level.ERROR }
        LogFilter.Warning -> entries.filter { it.level == LogEntry.Level.WARNING }
        LogFilter.Info -> entries.filter { it.level == LogEntry.Level.INFO }
        LogFilter.Debug -> entries.filter {
            it.level == LogEntry.Level.DEBUG || it.level == LogEntry.Level.VERBOSE
        }
    }

    companion object {
        const val SHARE_FILE_NAME = "anitrend-log-share.tmp"
        private const val DOWNLOADS_FILE_NAME = "AniTrend Logcat.txt"
    }
}
