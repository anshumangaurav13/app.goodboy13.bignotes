package app.goodboy13.bignotes.core.storage

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Explicit state model for auto-save pipeline.
 *
 * Guarantees that:
 * 1. Background persistence never runs while pen is in contact with screen (zero latency front-buffer guarantee).
 * 2. Rapid stroke completion cleanly debounces with zero leaked timers.
 * 3. All saves are serialized via [saveMutex] so concurrent flushes cannot race or overwrite each other.
 * 4. Failed saves remain dirty in [AutoSaveState.Error] rather than silently resetting to [AutoSaveState.Clean].
 */
sealed class AutoSaveState {
    object Clean : AutoSaveState()
    data class PenActive(val noteId: String) : AutoSaveState()
    data class Debouncing(val noteId: String, val job: Job) : AutoSaveState()
    data class Saving(val noteId: String, val job: Job) : AutoSaveState()
    data class Error(val noteId: String, val cause: Throwable) : AutoSaveState()
}

class AutoSaveCoordinator(
    private val scope: CoroutineScope,
    private val debounceDelayMs: Long = 1000L,
    private val onPerformSave: suspend (noteId: String) -> Unit
) {
    private val stateLock = Any()
    private val saveMutex = Mutex()
    private val pendingDirtyNoteIds = LinkedHashSet<String>()
    private val dirtyVersions = HashMap<String, Long>()
    private val _isActivelySaving = MutableStateFlow(false)
    val isActivelySaving: StateFlow<Boolean> = _isActivelySaving.asStateFlow()

    @Volatile
    var state: AutoSaveState = AutoSaveState.Clean
        private set

    val isDirty: Boolean
        get() = synchronized(stateLock) {
            state !is AutoSaveState.Clean || pendingDirtyNoteIds.isNotEmpty()
        }

    val currentDirtyNoteId: String?
        get() = synchronized(stateLock) {
            when (val s = state) {
                is AutoSaveState.Clean -> pendingDirtyNoteIds.firstOrNull()
                is AutoSaveState.PenActive -> s.noteId
                is AutoSaveState.Debouncing -> s.noteId
                is AutoSaveState.Saving -> s.noteId
                is AutoSaveState.Error -> s.noteId
            }
        }

    val isPenDown: Boolean
        get() = state is AutoSaveState.PenActive

    fun markDirty(noteId: String) {
        synchronized(stateLock) {
            pendingDirtyNoteIds.add(noteId)
            dirtyVersions[noteId] = (dirtyVersions[noteId] ?: 0L) + 1L
            when (val s = state) {
                is AutoSaveState.Clean, is AutoSaveState.Error -> {
                    scheduleDebounceLocked(noteId)
                }
                is AutoSaveState.PenActive -> {
                    state = AutoSaveState.PenActive(noteId)
                }
                is AutoSaveState.Debouncing -> {
                    s.job.cancel()
                    scheduleDebounceLocked(noteId)
                }
                is AutoSaveState.Saving -> {
                    // Keep noteId queued; executeSave will reschedule once the in-flight save completes
                }
            }
        }
    }

    @Volatile
    private var isPenCurrentlyDown: Boolean = false

    fun onPenContactChanged(down: Boolean, activeNoteId: String?) {
        synchronized(stateLock) {
            isPenCurrentlyDown = down
            if (down) {
                val noteId = activeNoteId ?: currentDirtyNoteId ?: return
                val current = state
                if (current is AutoSaveState.Debouncing) {
                    current.job.cancel()
                }
                if (current !is AutoSaveState.Saving) {
                    state = AutoSaveState.PenActive(noteId)
                }
            } else {
                val current = state
                if (current is AutoSaveState.PenActive) {
                    val target = pendingDirtyNoteIds.firstOrNull() ?: current.noteId
                    if (pendingDirtyNoteIds.isNotEmpty()) {
                        scheduleDebounceLocked(target)
                    } else {
                        state = AutoSaveState.Clean
                    }
                }
            }
        }
    }

    private fun scheduleDebounceLocked(noteId: String) {
        val job = scope.launch {
            delay(debounceDelayMs)
            executeSaveInternal(noteId)
        }
        state = AutoSaveState.Debouncing(noteId, job)
    }

    private suspend fun executeSaveInternal(noteId: String, scheduleNextOnSuccess: Boolean = true): Boolean {
        return saveMutex.withLock {
            val job = kotlin.coroutines.coroutineContext[Job]
            val versionAtStart: Long
            val shouldRun = synchronized(stateLock) {
                // Avoid saving a note that was explicitly cancelled while waiting for saveMutex
                if (!pendingDirtyNoteIds.contains(noteId)) {
                    versionAtStart = 0L
                    false
                } else {
                    versionAtStart = dirtyVersions[noteId] ?: 0L
                    if (job != null) {
                        state = AutoSaveState.Saving(noteId, job)
                    }
                    true
                }
            }
            if (!shouldRun) return@withLock true

            _isActivelySaving.value = true
            try {
                onPerformSave(noteId)
                synchronized(stateLock) {
                    // Only clear dirty state if no newer edit arrived while onPerformSave was running
                    if ((dirtyVersions[noteId] ?: 0L) == versionAtStart) {
                        pendingDirtyNoteIds.remove(noteId)
                    }
                    val current = state
                    if (current is AutoSaveState.Saving && current.job === job) {
                        val next = pendingDirtyNoteIds.firstOrNull()
                        if (next != null) {
                            if (isPenCurrentlyDown) {
                                state = AutoSaveState.PenActive(next)
                            } else if (scheduleNextOnSuccess) {
                                scheduleDebounceLocked(next)
                            } else {
                                state = AutoSaveState.Clean
                            }
                        } else {
                            state = if (isPenCurrentlyDown) AutoSaveState.PenActive(noteId) else AutoSaveState.Clean
                        }
                    }
                }
                true
            } catch (ce: CancellationException) {
                synchronized(stateLock) {
                    val current = state
                    if (current is AutoSaveState.Saving && current.job === job) {
                        val next = pendingDirtyNoteIds.firstOrNull()
                        if (next != null) {
                            if (isPenCurrentlyDown) {
                                state = AutoSaveState.PenActive(next)
                            } else {
                                // Only mark Error if the cancelled note itself is still dirty;
                                // cancelling noteA should not put an unrelated pending noteB into Error.
                                if (pendingDirtyNoteIds.contains(noteId)) {
                                    state = AutoSaveState.Error(noteId, ce)
                                } else {
                                    scheduleDebounceLocked(next)
                                }
                            }
                        } else {
                            state = AutoSaveState.Clean
                        }
                    }
                }
                throw ce
            } catch (t: Throwable) {
                synchronized(stateLock) {
                    // Keep noteId in pendingDirtyNoteIds so dirty state is never lost on failure
                    pendingDirtyNoteIds.add(noteId)
                    val current = state
                    if (current is AutoSaveState.Saving && current.job === job) {
                        state = AutoSaveState.Error(noteId, t)
                    }
                }
                false
            } finally {
                _isActivelySaving.value = false
            }
        }
    }

    fun cancel(noteId: String? = null) {
        synchronized(stateLock) {
            if (noteId == null) {
                pendingDirtyNoteIds.clear()
                dirtyVersions.clear()
                when (val s = state) {
                    is AutoSaveState.Debouncing -> s.job.cancel()
                    is AutoSaveState.Saving -> s.job.cancel()
                    else -> {}
                }
                state = AutoSaveState.Clean
            } else {
                pendingDirtyNoteIds.remove(noteId)
                dirtyVersions.remove(noteId)
                when (val s = state) {
                    is AutoSaveState.Debouncing -> if (s.noteId == noteId) {
                        s.job.cancel()
                        val next = pendingDirtyNoteIds.firstOrNull()
                        state = if (next != null) {
                            scheduleDebounceLocked(next)
                            state
                        } else {
                            AutoSaveState.Clean
                        }
                    }
                    is AutoSaveState.Saving -> if (s.noteId == noteId) {
                        s.job.cancel()
                    }
                    is AutoSaveState.PenActive -> if (s.noteId == noteId) {
                        state = AutoSaveState.Clean
                    }
                    is AutoSaveState.Error -> if (s.noteId == noteId) {
                        state = AutoSaveState.Clean
                    }
                    AutoSaveState.Clean -> {}
                }
            }
        }
    }

    suspend fun flushAndAwait(targetNoteId: String? = null): Boolean {
        val idsToFlush: List<String> = synchronized(stateLock) {
            val current = state
            if (current is AutoSaveState.Debouncing) {
                current.job.cancel()
            }
            if (targetNoteId != null) {
                pendingDirtyNoteIds.add(targetNoteId)
            }
            if (pendingDirtyNoteIds.isEmpty()) {
                return true
            }
            pendingDirtyNoteIds.toList()
        }
        var allSucceeded = true
        for (i in idsToFlush.indices) {
            val isLast = i == idsToFlush.lastIndex
            if (!executeSaveInternal(idsToFlush[i], scheduleNextOnSuccess = isLast)) {
                allSucceeded = false
            }
        }
        return allSucceeded
    }

    fun flushNow(targetNoteId: String? = null, onComplete: ((Boolean) -> Unit)? = null): Job? {
        val hasWork = synchronized(stateLock) {
            targetNoteId != null || pendingDirtyNoteIds.isNotEmpty()
        }
        if (!hasWork) {
            onComplete?.invoke(true)
            return null
        }
        return scope.launch {
            var ok = false
            try {
                ok = flushAndAwait(targetNoteId)
            } finally {
                onComplete?.invoke(ok)
            }
        }
    }
}
