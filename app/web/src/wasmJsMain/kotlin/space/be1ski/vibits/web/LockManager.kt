@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package space.be1ski.vibits.web

import kotlinx.coroutines.CompletableDeferred
import kotlin.js.Promise

private const val LOCK_NAME = "vibits"

/** `navigator.locks`. The browser gives a lock back by itself when its page is closed or reloaded. */
internal external interface LockManager : JsAny {
  fun request(
    name: String,
    options: LockOptions,
    callback: (lock: JsAny?) -> Promise<JsAny?>,
  ): Promise<JsAny?>
}

internal external interface LockOptions : JsAny {
  var ifAvailable: Boolean
}

/** Null on a page that is neither from HTTPS nor from localhost. */
internal fun lockManager(): LockManager? = js("navigator.locks ?? null")

/**
 * Asks for the lock of the app before the first suspension. Returns what gives it back, or null if it is taken and the
 * page does not want to wait.
 */
internal suspend fun LockManager.take(waits: Boolean): (() -> Unit)? {
  val answer = CompletableDeferred<(() -> Unit)?>()
  request(LOCK_NAME, noLockOptions().also { it.ifAvailable = !waits }) { lock ->
    // The browser takes the lock back when this promise is fulfilled
    Promise { fulfil, _ ->
      if (lock == null) {
        fulfil(null)
        answer.complete(null)
      } else {
        answer.complete { fulfil(null) }
      }
    }
  }
  return answer.await()
}

private fun noLockOptions(): LockOptions = js("({})")
