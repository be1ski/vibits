package space.be1ski.vibits.feature.mode.domain.repository

import space.be1ski.vibits.core.platform.mode.AppMode

interface AppModeRepository {
  fun loadMode(): AppMode

  fun saveMode(mode: AppMode)

  /** Returns when the disk holds [mode]. If that fails, it throws, and the mode is what it was. */
  suspend fun saveModeOnDisk(mode: AppMode)

  /** The same for no mode at all. */
  suspend fun forgetMode()
}
