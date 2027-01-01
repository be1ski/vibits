@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package space.be1ski.vibits.web

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.w3c.dom.PageTransitionEvent
import org.w3c.dom.StorageEvent
import org.w3c.dom.events.Event
import org.w3c.dom.pointerevents.PointerEvent
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.homescreen.di.AppGraph
import space.be1ski.vibits.feature.mode.data.platform.KEY_APP_MODE
import space.be1ski.vibits.feature.mode.data.platform.readModeChoiceId
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val TAG = "LiveTab"

/**
 * The unsaved texts of a stopped page for the next page of the same tab, or null when there are none.
 * They are in the history because they belong to this tab, outlive a reload and have room when the storage is full.
 * Nobody else may write there. Of the Web libraries only `BrowserInput` of navigationevent does, and nothing uses it:
 * check that again after an update of Compose.
 *
 * The first line says which choice of a mode they belong to. After a reset in another tab it is another one, and a tab
 * that was unloaded by then has not heard of the reset.
 */
private var savedDrafts: String?
  get() {
    val owner = ownerOfDrafts()
    return (window.history.state as? JsString)?.toString()?.takeIf { it.startsWith(owner) }?.removePrefix(owner)
  }
  set(value) = window.history.replaceState(value?.let { ownerOfDrafts() + it }?.toJsString(), "")

private fun ownerOfDrafts() = "${readModeChoiceId()}\n"

/**
 * Lets only one tab work at a time: all tabs share `localStorage`, but each has its own list and account in memory. The
 * tab that works holds a lock of the browser, and gives it back once everything it had begun is over.
 *
 * A page looks once it is visible whether the lock is free, and then calls [start]. Otherwise it calls [showTaken] with
 * the action of the button: that writes a new ID into the storage, which tells the working tab to stop, and waits for the
 * lock. [stop] returns when the work of the page is over.
 *
 * A stopped page keeps its last picture until the user comes to it, and then reloads. Only the user causes a reload, so
 * two tabs cannot reload each other for ever.
 */
internal fun runAsLiveTab(
  start: (savedDrafts: String?) -> Unit,
  showTaken: (useHere: () -> Unit) -> Unit,
  stop: suspend () -> Unit,
) {
  val locks = lockManager()
  if (locks == null) {
    Log.e(TAG, "Vibits needs navigator.locks, and the browser has it only on a page from HTTPS or from localhost")
    return
  }
  val tab = LiveTab(locks, start, showTaken, stop)
  window.addEventListener("storage") { tab.onStorageChange(it as StorageEvent) }
  window.addEventListener("visibilitychange") { tab.lookIfVisible() }
  // A page out of the history can have lost its lock. Every load ends with this event too, but is not persisted
  window.addEventListener("pageshow") { if ((it as PageTransitionEvent).persisted) tab.startAnew() }
  tab.lookIfVisible()
}

private class LiveTab(
  private val locks: LockManager,
  private val start: (savedDrafts: String?) -> Unit,
  private val showTaken: (useHere: () -> Unit) -> Unit,
  private val stop: suspend () -> Unit,
) {
  private val scope = MainScope()
  private var hasLooked = false
  private var isAsking = false

  /** The ID that the storage must still have when the page gets the lock, and while it works. */
  private var liveId: String? = null
  private var work: LiveWork? = null

  fun lookIfVisible() {
    if (!hasLooked && isPageVisible()) {
      hasLooked = true
      launchNow { if (!startIfFree()) showTaken(::useHere) }
    }
  }

  fun onStorageChange(event: StorageEvent) {
    work?.stopUnlessLive()
    // A reset in the live tab is meant for the kept texts of every other tab too
    if (event.isAppReset()) savedDrafts = null
  }

  fun startAnew() {
    work?.end()
    window.location.reload()
  }

  private fun useHere() {
    if (work != null) return
    // Before anything that takes time: of several pages the one pressed last has to be the one in the storage
    val newId = writeNewLiveTabId()
    if (newId != null) liveId = newId
    // One request is enough for a page
    if (isAsking) return
    isAsking = true
    launchNow {
      // Without room for the ID the working tab does not hear of this one, and waiting for it could last for ever
      if (newId != null) startWithLock(waits = true) else startIfFree()
      isAsking = false
    }
  }

  private suspend fun startIfFree(): Boolean {
    liveId = readLiveTabId()
    return startWithLock(waits = false)
  }

  /**
   * Returns false if the lock is taken, or if the storage has another ID than [liveId] once the page has the lock: then
   * the user has pressed the button in another tab since, and that one waits for it.
   */
  private suspend fun startWithLock(waits: Boolean): Boolean {
    val giveBack = locks.take(waits) ?: return false
    val isLive = readLiveTabId() == liveId
    if (isLive) startWork(giveBack) else giveBack()
    return isLive
  }

  private fun startWork(giveBack: () -> Unit) {
    val drafts = savedDrafts
    savedDrafts = null

    // Only a press changes an ID, or a start could overwrite a press of the same moment. But the first ID has to be there
    // before the storage is full: then it has no room for a new one, and can still replace one
    if (liveId == null) liveId = writeNewLiveTabId()
    work =
      LiveWork(liveId) {
        launchNow {
          stop()
          giveBack()
        }
      }.also { it.giveWayToOtherTabs() }
    start(drafts)
  }

  /** What an event of the page begins is done within the same event up to the first suspension. */
  private fun launchNow(block: suspend CoroutineScope.() -> Unit) {
    scope.launch(start = CoroutineStart.UNDISPATCHED, block = block)
  }
}

/** The work of a page that holds the lock. It ends when the storage has another ID than [liveId]. */
private class LiveWork(
  private val liveId: String?,
  private val stop: () -> Unit,
) {
  private var isStopped = false
  private var nextReload = TimeSource.Monotonic.markNow()

  fun end() {
    if (!isStopped) {
      isStopped = true
      saveDrafts()
      stop()
    }
  }

  fun giveWayToOtherTabs() {
    window.addEventListener("focus") { onUserCame() }
    // Without the focus the window was only uncovered, and the user can be in another one
    window.addEventListener("visibilitychange") { if (isPageVisible() && document.hasFocus()) onUserCame() }
    // A window that has the focus already gets no focus event, and a screen reader can click without a press.
    // The capture phase comes before Compose
    listOf("pointerdown", "pointerup", "keydown", "keyup", "click").forEach { window.addEventListener(it, ::onPress, true) }
    // Compose resumes the app also for a pen that only hovers, and that starts a sync. It is not yet the user, so no reload
    onPenOrTouchMove(::stopUnlessLive)
  }

  fun stopUnlessLive() {
    if (readLiveTabId() != liveId) end()
  }

  private fun onUserCame() {
    // The browser can hold the storage event back while a tab sleeps
    stopUnlessLive()
    if (isStopped && nextReload.hasPassedNow()) {
      // One arrival is several events. A later one counts again, because the user can have broken the load off
      nextReload = TimeSource.Monotonic.markNow() + 5.seconds
      window.location.reload()
    }
  }

  private fun onPress(event: Event) {
    onUserCame()
    // Compose would still call the click handlers of the old picture, also at the end of a press from before the stop
    if (isStopped) event.stopPropagation()
  }
}

private fun onPenOrTouchMove(act: () -> Unit) =
  window.addEventListener("pointermove", { if ((it as PointerEvent).pointerType != "mouse") act() }, true)

/** Not read from the storage: the event can be late, and a mode can be stored again by then. */
private fun StorageEvent.isAppReset(): Boolean = key == KEY_APP_MODE && newValue == null

private fun saveDrafts() {
  val featuresHolder = AppGraph.getFeaturesHolder()
  // With another account in the stores the next page would take the texts for those of that account
  savedDrafts = if (featuresHolder.isBehindStores()) null else featuresHolder.saveDrafts()
}

private fun isPageVisible(): Boolean = js("document.visibilityState === 'visible'")
