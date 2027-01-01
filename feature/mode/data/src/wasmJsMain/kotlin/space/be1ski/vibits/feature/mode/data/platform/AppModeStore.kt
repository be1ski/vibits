package space.be1ski.vibits.feature.mode.data.platform

import kotlinx.browser.localStorage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.mode.data.LocalAppMode
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

const val KEY_APP_MODE = "vibits.app_mode"
private const val KEY_MODE_CHOICE_ID = "vibits.mode_choice_id"

/** Another one each time a mode is chosen while none is stored, as after a reset. */
fun readModeChoiceId(): String? = localStorage.getItem(KEY_MODE_CHOICE_ID)

actual fun createAppModeStore(): AppModeStore = WasmAppModeStore()

private class WasmAppModeStore : AppModeStore {
  override fun load(): LocalAppMode {
    val modeName = localStorage.getItem(KEY_APP_MODE)
    val mode = modeName?.let { runCatching { AppMode.valueOf(it) }.getOrNull() } ?: AppMode.NOT_SELECTED
    return LocalAppMode(mode = mode)
  }

  @OptIn(ExperimentalUuidApi::class)
  override fun save(mode: LocalAppMode) {
    if (mode.mode == AppMode.NOT_SELECTED) {
      localStorage.removeItem(KEY_APP_MODE)
    } else {
      if (localStorage.getItem(KEY_APP_MODE) == null) localStorage.setItem(KEY_MODE_CHOICE_ID, Uuid.random().toString())
      localStorage.setItem(KEY_APP_MODE, mode.mode.name)
    }
  }

  override fun saveOnDisk(mode: LocalAppMode) = save(mode)
}
