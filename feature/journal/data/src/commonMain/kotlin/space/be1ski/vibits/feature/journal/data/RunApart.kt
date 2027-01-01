package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Null when [block] was cancelled on its own, as by a timeout or by a client that was closed: that ends its inner job alone.
 * Let through, such a cancellation would end the pass without a word, and no other would ever start.
 * When the caller is cancelled, this ends with it.
 */
internal suspend fun <T : Any> runApart(block: suspend () -> T): T? =
  coroutineScope {
    var result: T? = null
    launch { result = block() }.join()
    result
  }
