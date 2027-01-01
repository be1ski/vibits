package space.be1ski.vibits.core.platform.storage

import kotlinx.browser.localStorage

private const val KEY = "memos_offline_data"

actual fun createOldOfflineData(): OldOfflineData = WasmOldOfflineData()

private class WasmOldOfflineData : OldOfflineData {
  @OptIn(ExperimentalWasmJsInterop::class)
  override suspend fun isThere(): Boolean? =
    try {
      localStorage.getItem(KEY) != null
    } catch (_: JsException) {
      // The browser keeps its storage from the page
      null
    }

  override suspend fun text(): String = checkNotNull(localStorage.getItem(KEY)) { "The browser keeps no '$KEY'" }
}
