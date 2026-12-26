package app.goodboy13.bignotes.core.storage

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class AutoSaveCoordinatorTest {

    @Test
    fun failedSaveKeepsDirtyFlagInErrorState() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val attempts = AtomicInteger(0)
            val coordinator = AutoSaveCoordinator(scope, debounceDelayMs = 10_000L) {
                if (attempts.incrementAndGet() == 1) {
                    throw RuntimeException("Simulated disk full")
                }
            }

            coordinator.markDirty("note_1")
            coordinator.flushAndAwait("note_1")

            assertTrue("Failed save must remain dirty", coordinator.isDirty)
            assertTrue(coordinator.state is AutoSaveState.Error)

            coordinator.flushAndAwait("note_1")
            assertEquals(2, attempts.get())
            assertFalse("Retry success must clear dirty state", coordinator.isDirty)
            assertTrue(coordinator.state is AutoSaveState.Clean)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun markDirtyDuringInFlightSaveSchedulesFollowUp() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val firstSaveStarted = CompletableDeferred<Unit>()
            val releaseFirstSave = CompletableDeferred<Unit>()
            val saves = AtomicInteger(0)

            val coordinator = AutoSaveCoordinator(scope, debounceDelayMs = 20L) {
                val n = saves.incrementAndGet()
                if (n == 1) {
                    firstSaveStarted.complete(Unit)
                    releaseFirstSave.await()
                }
            }

            coordinator.markDirty("note_1")
            val flushJob = launch { coordinator.flushAndAwait("note_1") }
            withTimeout(2_000L) { firstSaveStarted.await() }

            // Edit arrives while save #1 is in flight
            coordinator.markDirty("note_1")
            releaseFirstSave.complete(Unit)
            flushJob.join()

            assertTrue("New edit during save must keep coordinator dirty until saved", coordinator.isDirty)

            // Wait for follow-up debounce save #2
            withTimeout(2_000L) {
                while (saves.get() < 2 || coordinator.isDirty) {
                    kotlinx.coroutines.delay(10L)
                }
            }
            assertEquals(2, saves.get())
            assertFalse(coordinator.isDirty)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun flushTargetDoesNotDropOtherPendingNote() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val saved = mutableListOf<String>()
            val coordinator = AutoSaveCoordinator(scope, debounceDelayMs = 10_000L) { id ->
                synchronized(saved) { saved.add(id) }
            }

            coordinator.markDirty("note_a")
            coordinator.markDirty("note_b")
            coordinator.flushAndAwait("note_b")

            assertTrue(saved.contains("note_a"))
            assertTrue(saved.contains("note_b"))
            assertFalse(coordinator.isDirty)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun isActivelySavingOnlyTrueDuringInFlightSave() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val saveEntered = CompletableDeferred<Unit>()
            val releaseSave = CompletableDeferred<Unit>()
            val coordinator = AutoSaveCoordinator(scope, debounceDelayMs = 10_000L) {
                saveEntered.complete(Unit)
                releaseSave.await()
            }

            assertFalse(coordinator.isActivelySaving.value)
            coordinator.onPenContactChanged(true, "note_1")
            coordinator.markDirty("note_1")
            assertFalse("PenActive must not pulse saving indicator", coordinator.isActivelySaving.value)

            coordinator.onPenContactChanged(false, "note_1")
            assertFalse("Debouncing must not pulse saving indicator", coordinator.isActivelySaving.value)

            val flushJob = launch { coordinator.flushAndAwait("note_1") }
            withTimeout(2_000L) { saveEntered.await() }
            assertTrue("In-flight save must pulse saving indicator", coordinator.isActivelySaving.value)

            releaseSave.complete(Unit)
            flushJob.join()
            assertFalse("Completed save must stop pulsing immediately", coordinator.isActivelySaving.value)
        } finally {
            scope.cancel()
        }
    }
}
