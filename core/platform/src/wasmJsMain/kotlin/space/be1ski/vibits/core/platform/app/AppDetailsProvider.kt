package space.be1ski.vibits.core.platform.app

import space.be1ski.vibits.core.env.BuildConfig

/**
 * Web implementation.
 */
actual class AppDetailsProvider {
  actual fun load(): AppDetails =
    AppDetails(
      version = "web ${BuildConfig.APP_VERSION}",
      environment = "web",
      credentialsStore = "localStorage",
      memosDatabase = "in-memory",
      offlineStorage = "localStorage",
    )
}
