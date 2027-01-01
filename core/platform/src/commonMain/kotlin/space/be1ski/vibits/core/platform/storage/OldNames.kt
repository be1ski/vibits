package space.be1ski.vibits.core.platform.storage

import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.platform.logging.platformLog

private const val TAG = "OldStores"

/** `-journal`, `-wal` and `-shm` are of SQLite, `.lck` is of Room. */
internal val OLD_DATABASE_FILES = listOf("memos.db", "memos.db-journal", "memos.db-wal", "memos.db-shm", "memos.db.lck")

/** What the old versions kept under the same name on iOS and on the web. */
internal val OLD_SETTINGS_KEYS =
  listOf(
    "online_account",
    "offline_onboarding_completed",
    "ui_time_range_tab",
    "ui_habits_time_range_tab",
    "ui_posts_time_range_tab",
    "ui_language",
    "ui_theme",
    "ui_memos_auto_sync_debounce_seconds",
    "prefs_migrated_v1",
    "last_seen_app_version",
  )

private val OLD_WEB_KEYS = OLD_SETTINGS_KEYS + listOf("vibits_base_url", "vibits_token", "vibits_app_mode", "vibits_live_tab")
private const val OLD_WEB_QUEUE_PREFIX = "vibits_sync_operation_"

/** [keys] are all keys of the storage of the browser. Nobody else may have written there, but the new names stay. */
internal fun deleteOldWebKeys(
  keys: List<String>,
  remove: (String) -> Unit,
) = keys
  .filter { it in OLD_WEB_KEYS || it.startsWith(OLD_WEB_QUEUE_PREFIX) }
  .forEach { key -> deleteOld(key) { remove(key) } }

/** A failure goes to the log and keeps nobody from deleting the rest. */
internal fun deleteOld(
  name: String,
  delete: () -> Unit,
) {
  runCatching(delete).onFailure { platformLog(LogLevel.WARN, TAG, "'$name' was not deleted: $it") }
}
