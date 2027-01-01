package space.be1ski.vibits.core.platform.app

import java.nio.file.Path
import java.nio.file.Paths

object DesktopStoragePaths {
  private const val ENVIRONMENT_PROPERTY = "vibits.env"
  private const val VERSION_PROPERTY = "vibits.version"
  private val ENVIRONMENT_NAME = Regex("[a-z0-9_-]+")

  fun appVersion(): String =
    System.getProperty(VERSION_PROPERTY)?.takeIf { it.isNotBlank() }
      ?: DesktopStoragePaths::class.java.`package`?.implementationVersion
      ?: "dev"

  fun preferencesNode(): String = "vibits-${environmentLabel()}"

  fun appDataDir(): Path = systemDataDir().resolve("Vibits-${environmentLabel()}").also { it.toFile().mkdirs() }

  fun databasePath(): String = oldDataDir().also { it.toFile().mkdirs() }.resolve("memos.db").toString()

  /** The folder of versions up to 1.9.0. It can be missing. */
  fun oldDataDir(): Path = systemDataDir().resolve("Memos-${environmentLabel()}")

  /** The node of versions up to 1.9.0. */
  fun oldPreferencesNode(): String {
    val env = environmentLabel()
    return if (env == "prod") "space.be1ski.vibits" else "space.be1ski.vibits.$env"
  }

  fun offlineMemosPath(): String {
    val env = environmentLabel()
    val folder = if (env == "prod") "Vibits" else "Vibits-$env"
    return Paths.get(System.getProperty("user.home"), "Documents", folder, "memos.json").toString()
  }

  /** The installed app has none set. */
  fun environmentLabel(): String {
    val name =
      System
        .getProperty(ENVIRONMENT_PROPERTY)
        .orEmpty()
        .trim()
        .lowercase()
        .ifEmpty { "prod" }
    // "prod/" would lead to the files of the installed app, and a node "a/b" goes together with the node "a"
    require(ENVIRONMENT_NAME.matches(name)) { "$ENVIRONMENT_PROPERTY='$name': only letters, digits, '-' and '_' are allowed" }
    return name
  }

  private fun systemDataDir(): Path {
    val osName = System.getProperty("os.name").lowercase()
    val home = System.getProperty("user.home")
    return when {
      osName.contains("mac") -> Paths.get(home, "Library", "Application Support")
      osName.contains("win") -> {
        val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
        if (appData != null) Paths.get(appData) else Paths.get(home, "AppData", "Roaming")
      }
      else -> {
        val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
        if (xdg != null) Paths.get(xdg) else Paths.get(home, ".local", "share")
      }
    }
  }
}
