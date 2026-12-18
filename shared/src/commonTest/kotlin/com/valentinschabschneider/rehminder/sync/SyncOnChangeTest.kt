package com.valentinschabschneider.rehminder.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SyncOnChangeTest {
    private val waiting = MutableStateFlow(emptySet<String>())
    private val refused = mutableSetOf<String>()
    private var started = 0
    private var finished = 0

    /** Takes 10 seconds and uploads everything that isn't refused halfway through. */
    private fun TestScope.start() = backgroundScope.launch {
        syncOnChange(waiting) {
            started++
            delay(5.seconds)
            waiting.value = waiting.value.filter { it in refused }.toSet()
            delay(5.seconds)
            finished++
        }
    }

    @Test
    fun theUploadDoesNotCancelItsOwnSync() = runTest {
        start()
        waiting.value = setOf("a")
        advanceTimeBy(60.seconds)
        assertEquals(1 to 1, started to finished)
    }

    @Test
    fun quickEditsGoTogether() = runTest {
        start()
        for (edit in 1..5) {
            waiting.value = setOf("a $edit")
            advanceTimeBy(1.seconds)
        }
        advanceTimeBy(60.seconds)
        assertEquals(1, started)
    }

    @Test
    fun aRefusedChangeIsNotTriedOverAndOver() = runTest {
        refused += "bad"
        start()
        waiting.value = setOf("bad")
        advanceTimeBy(600.seconds)
        assertEquals(1, started)
    }

    @Test
    fun laterChangesSyncEvenWhileOneIsRefused() = runTest {
        refused += "bad 1"
        start()
        waiting.value = setOf("bad 1")
        advanceTimeBy(60.seconds)
        waiting.value += "good"
        advanceTimeBy(60.seconds)
        assertEquals(2, finished)

        // The user fixes the refused one.
        waiting.value = setOf("bad 2")
        advanceTimeBy(60.seconds)
        assertEquals(3, finished)
        assertEquals(emptySet(), waiting.value)
    }

    @Test
    fun aChangeDuringASyncGetsItsOwn() = runTest {
        start()
        waiting.value = setOf("a")
        advanceTimeBy(9.seconds) // Uploaded, but still downloading.
        waiting.value = setOf("b")
        advanceTimeBy(60.seconds)
        assertEquals(2 to 2, started to finished)
    }
}
