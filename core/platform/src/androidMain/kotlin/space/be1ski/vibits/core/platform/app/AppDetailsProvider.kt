package space.be1ski.vibits.core.platform.app

import android.os.Environment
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
        offlineStorage = "memos.json",
      )
    }
    val context = AndroidContextHolder.context
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
    val versionName = packageInfo.versionName ?: "unknown"
    val documentsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
    val offlinePath = documentsDir?.let { File(it, "memos.json").absolutePath } ?: "memos.json"
    return AppDetails(
      version = versionName,
      environment = "android",
      credentialsStore = "SharedPreferences(vibits_connection)",
      offlineStorage = offlinePath,
    )
  }
}
