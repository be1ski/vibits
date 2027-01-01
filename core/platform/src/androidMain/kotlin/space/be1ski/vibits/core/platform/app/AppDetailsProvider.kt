package space.be1ski.vibits.core.platform.app

import java.io.File

/**
 * Android implementation.
 */
actual class AppDetailsProvider {
  actual fun load(): AppDetails {
    if (!AndroidContextHolder.isReady()) {
      return AppDetails(
        version = "unknown",
        environment = "unknown",
        credentialsStore = "SharedPreferences(vibits_connection)",
        offlineStorage = "offline.json",
      )
    }
    val context = AndroidContextHolder.context
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
    val versionName = packageInfo.versionName ?: "unknown"
    return AppDetails(
      version = versionName,
      environment = "android",
      credentialsStore = "SharedPreferences(vibits_connection)",
      offlineStorage = File(context.filesDir, "offline.json").absolutePath,
    )
  }
}
