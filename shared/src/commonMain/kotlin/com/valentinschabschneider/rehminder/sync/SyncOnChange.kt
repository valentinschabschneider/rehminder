package com.valentinschabschneider.rehminder.sync

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce

/** Quick edits go together in one upload. */
private val QUIET_TIME = 3.seconds

/**
 * Calls [sync] a few seconds after something new waits for its upload. [waiting] names every waiting change, and is
 * empty without an account. A sync that started is never cancelled from here.
 */
@OptIn(FlowPreview::class)
internal suspend fun syncOnChange(waiting: Flow<Set<String>>, sync: suspend () -> Unit) {
    // Tried before and still waiting, such as a change the server refuses. Only another change is a reason to try again.
    var tried = emptySet<String>()
    waiting.debounce(QUIET_TIME).collect { changes ->
        val isNew = !tried.containsAll(changes)
        tried = changes
        if (isNew) sync()
    }
}
