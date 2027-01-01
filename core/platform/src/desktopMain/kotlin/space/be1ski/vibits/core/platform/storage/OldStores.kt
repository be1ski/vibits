package space.be1ski.vibits.core.platform.storage

import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import java.nio.file.Files
import java.util.prefs.Preferences

/** Only those of the own environment: a run from sources must not delete the stores of the installed app. */
actual fun deleteOldStores() {
  val folder = DesktopStoragePaths.oldDataDir()
  OLD_DATABASE_FILES.forEach { name ->
    deleteOld(name) { Files.deleteIfExists(folder.resolve(name)) }
  }
  val node = DesktopStoragePaths.oldPreferencesNode()
  deleteOld(node) {
    val root = Preferences.userRoot()
    if (root.nodeExists(node)) {
      root.node(node).removeNode()
      root.flush()
    }
  }
}
