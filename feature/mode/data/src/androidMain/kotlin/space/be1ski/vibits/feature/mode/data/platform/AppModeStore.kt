package space.be1ski.vibits.feature.mode.data.platform

import android.content.Context
import android.content.SharedPreferences
import space.be1ski.vibits.core.platform.app.AndroidContextHolder
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.mode.data.LocalAppMode
import java.io.IOException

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
    edit(mode)?.apply()
  }

  override fun saveOnDisk(mode: LocalAppMode) {
    if (edit(mode)?.commit() == false) throw IOException("The disk did not take the mode")
  }

  private fun edit(mode: LocalAppMode): SharedPreferences.Editor? {
    if (!AndroidContextHolder.isReady()) {
      return null
    }
    val editor = AndroidContextHolder.context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit()
    return if (mode.mode == AppMode.NOT_SELECTED) editor.remove(keyMode) else editor.putString(keyMode, mode.mode.name)
  }
}
