package space.be1ski.vibits.feature.mode.data.test

import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.mode.data.LocalAppMode
import space.be1ski.vibits.feature.mode.data.platform.AppModeStore

/** As on Android: [stored], the memory, takes a value that the disk refuses too. [save] does not tell of that. */
class FakeAppModeStore(
  initial: LocalAppMode = LocalAppMode(mode = AppMode.NOT_SELECTED),
) : AppModeStore {
  var stored: LocalAppMode = initial
    private set
  var onDisk: LocalAppMode = initial
    private set
  var saveCalls: Int = 0
    private set

  /** What the next calls of [saveOnDisk] throw, one each. */
  val failures = mutableListOf<Throwable>()

  override fun load(): LocalAppMode = stored

  override fun save(mode: LocalAppMode) {
    stored = mode
    saveCalls += 1
  }

  override fun saveOnDisk(mode: LocalAppMode) {
    stored = mode
    failures.removeFirstOrNull()?.let { throw it }
    onDisk = mode
  }
}
