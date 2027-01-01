package space.be1ski.vibits.core.platform.storage

/** What versions up to 1.9.0 stored in Offline. It is somebody's only copy: nothing here looks into it or changes it. */
interface OldOfflineData {
  /** Null when that cannot be told. */
  suspend fun isThere(): Boolean?

  /** The text as it lies there. Throws when there is none, when it does not open and when it is no text. */
  suspend fun text(): String
}

expect fun createOldOfflineData(): OldOfflineData
