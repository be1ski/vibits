package space.be1ski.vibits.feature.mode.data.platform

import android.content.Context
import androidx.core.content.edit
import space.be1ski.vibits.core.platform.app.AndroidContextHolder
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.mode.data.LocalAppMode

actual fun createAppModeStore(): AppModeStore = AndroidAppModeStore()

private class AndroidAppModeStore : AppModeStore {
  private val prefsName = "vibits_mode"
  private val keyMode = "app_mode"

  override fun load(): LocalAppMode {
    if (!AndroidContextHolder.isReady()) {
      return LocalAppMode(mode = AppMode.NOT_SELECTED)
    }
    val prefs = AndroidContextHolder.context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    val modeName = prefs.getString(keyMode, null)
    val mode = modeName?.let { runCatching { AppMode.valueOf(it) }.getOrNull() } ?: AppMode.NOT_SELECTED
    return LocalAppMode(mode = mode)
  }

  override fun save(mode: LocalAppMode) {
    if (!AndroidContextHolder.isReady()) {
      return
    }
    val prefs = AndroidContextHolder.context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    prefs.edit {
      if (mode.mode == AppMode.NOT_SELECTED) remove(keyMode) else putString(keyMode, mode.mode.name)
    }
  }
}
