@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package space.be1ski.vibits.web

import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.dom.PageTransitionEvent
import org.w3c.dom.StorageEvent
import org.w3c.dom.events.Event
import org.w3c.dom.pointerevents.PointerEvent
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.homescreen.di.AppGraph
import space.be1ski.vibits.feature.mode.data.platform.KEY_APP_MODE
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val LIVE_TAB_KEY = "vibits_live_tab"

/**
 * The unsaved texts of a stopped page for the next page of the same tab, or null when there are none.
 * They are in the history because they belong to this tab, outlive a reload and have room when the storage is full.
 * Nobody else may write there. Of the Web libraries only `BrowserInput` of navigationevent does, and nothing uses it:
 * check that again after an update of Compose.
 */
private var savedDrafts: String?
  get() = (window.history.state as? JsString)?.toString()
  set(value) = window.history.replaceState(value?.toJsString(), "")

/**
 * Lets only the tab that was opened or reloaded last work: all tabs share `localStorage`, but each has its own list and
 * account in memory. Calls [start] once the page is visible, and [stop] when another tab works instead. A stopped page
 * keeps its last picture until the user comes to it, and then reloads. Only the user causes a reload, so two tabs
 * cannot reload each other for ever.
 */
internal fun runAsLiveTab(
  start: (savedDrafts: String?) -> Unit,
  stop: () -> Unit,
) {
  var isStarted = false

  fun startIfVisible() {
    if (!isStarted && isPageVisible()) {
      isStarted = true
      goLive(start, stop)
    }
  }
  window.addEventListener("visibilitychange") { startIfVisible() }
  startIfVisible()
}

@OptIn(ExperimentalUuidApi::class)
private fun goLive(
  start: (savedDrafts: String?) -> Unit,
  stop: () -> Unit,
) {
  val drafts = savedDrafts
  if (drafts != null) savedDrafts = null

  // Every ID has the same length, so a full storage can still replace the one of another tab
  val id = Uuid.random().toString()
  val isStored = runCatching { localStorage.setItem(LIVE_TAB_KEY, id) }.isSuccess
  // Without its ID in the storage the tab would take itself for another one
  if (isStored) giveWayToOtherTabs(id, stop)

  start(drafts)
}

private fun giveWayToOtherTabs(
  id: String,
  stop: () -> Unit,
) {
  var isStopped = false
  var nextReload = TimeSource.Monotonic.markNow()

  fun stopUnlessLive() {
    if (!isStopped && localStorage.getItem(LIVE_TAB_KEY) != id) {
      isStopped = true
      saveDrafts()
      stop()
    }
  }

  fun onUserCame() {
    // The browser can hold the storage event back while a tab sleeps
    stopUnlessLive()
    if (isStopped && nextReload.hasPassedNow()) {
      // One arrival is several events. A later one counts again, because the user can have broken the load off
      nextReload = TimeSource.Monotonic.markNow() + 5.seconds
      window.location.reload()
    }
  }

  fun onPress(event: Event) {
    onUserCame()
    // Compose would still call the click handlers of the old picture, also at the end of a press from before the stop
    if (isStopped) event.stopPropagation()
  }

  window.addEventListener("storage") {
    stopUnlessLive()
    // A reset in the live tab is meant for the kept texts too
    if ((it as StorageEvent).isAppReset()) savedDrafts = null
  }
  window.addEventListener("focus") { onUserCame() }
  // Every load ends with this event too, and only a page that comes out of the history is persisted
  window.addEventListener("pageshow") { if ((it as PageTransitionEvent).persisted) onUserCame() }
  // Without the focus the window was only uncovered, and the user can be in another one
  window.addEventListener("visibilitychange") { if (isPageVisible() && document.hasFocus()) onUserCame() }
  // A window that has the focus already gets no focus event, and a screen reader can click without a press.
  // The capture phase comes before Compose
  listOf("pointerdown", "pointerup", "keydown", "keyup", "click").forEach { window.addEventListener(it, ::onPress, true) }
  // Compose resumes the app also for a pen that only hovers, and that starts a sync. It is not yet the user, so no reload
  onPenOrTouchMove(::stopUnlessLive)
}

private fun onPenOrTouchMove(act: () -> Unit) =
  window.addEventListener("pointermove", { if ((it as PointerEvent).pointerType != "mouse") act() }, true)

/** Not read from the storage: the event can be late, and a mode can be stored again by then. */
private fun StorageEvent.isAppReset(): Boolean = key == KEY_APP_MODE && newValue == AppMode.NOT_SELECTED.name

private fun saveDrafts() {
  val featuresHolder = AppGraph.getFeaturesHolder()
  // With another account in the stores the next page would take the texts for those of that account
  savedDrafts = if (featuresHolder.isBehindStores()) null else featuresHolder.saveDrafts()
}

private fun isPageVisible(): Boolean = js("document.visibilityState === 'visible'")
