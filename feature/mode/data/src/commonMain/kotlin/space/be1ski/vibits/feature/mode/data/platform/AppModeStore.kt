package space.be1ski.vibits.feature.mode.data.platform

import space.be1ski.vibits.feature.mode.data.LocalAppMode

interface AppModeStore {
  fun load(): LocalAppMode

  /** [load] gives it at once, the disk gets it later. */
  fun save(mode: LocalAppMode)

  /** Returns when it is on the disk, else throws. What [load] gives after a failure is not said. */
  fun saveOnDisk(mode: LocalAppMode)
}

expect fun createAppModeStore(): AppModeStore
