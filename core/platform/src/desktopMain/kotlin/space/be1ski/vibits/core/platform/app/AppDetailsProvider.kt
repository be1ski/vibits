package space.be1ski.vibits.core.platform.app

/**
 * Desktop implementation.
 */
actual class AppDetailsProvider {
  actual fun load(): AppDetails =
    AppDetails(
      version = DesktopStoragePaths.appVersion(),
      environment = DesktopStoragePaths.environmentLabel(),
      credentialsStore = "Preferences(${DesktopStoragePaths.preferencesNode()})",
      memosDatabase = DesktopStoragePaths.databasePath(),
      offlineStorage = DesktopStoragePaths.offlineMemosPath(),
    )
}
