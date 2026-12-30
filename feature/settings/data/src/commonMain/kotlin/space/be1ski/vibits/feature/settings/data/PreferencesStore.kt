package space.be1ski.vibits.feature.settings.data

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.platform.storage.KeyValueStore
import space.be1ski.vibits.feature.settings.domain.model.DEFAULT_SYNC_DEBOUNCE_SECONDS

internal interface PreferencesStore {
  fun load(): LocalUserPreferences

  fun save(preferences: LocalUserPreferences)
}

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
internal class PreferencesStoreImpl(
  private val store: KeyValueStore,
  private val migration: PreferencesKeyMigration = PreferencesKeyMigration(store),
) : PreferencesStore {
  override fun load(): LocalUserPreferences {
    migration.runOnce(KEY_LEGACY_TAB)
    val defaultTab = LocalUserPreferences.DEFAULT_TIME_RANGE_TAB
    val defaultLanguage = LocalUserPreferences.DEFAULT_LANGUAGE
    val defaultTheme = LocalUserPreferences.DEFAULT_THEME
    val defaultMemosAutoSyncDebounceSeconds = DEFAULT_SYNC_DEBOUNCE_SECONDS.toLong()
    return LocalUserPreferences(
      postsTimeRangeTab = store.getString(KEY_POSTS_TAB, defaultTab) ?: defaultTab,
      language = store.getString(KEY_LANGUAGE, defaultLanguage) ?: defaultLanguage,
      theme = store.getString(KEY_THEME, defaultTheme) ?: defaultTheme,
      memosAutoSyncDebounceSeconds =
        store
          .getString(KEY_MEMOS_AUTO_SYNC_DEBOUNCE_SECONDS, defaultMemosAutoSyncDebounceSeconds.toString())
          ?.toLongOrNull()
          ?: defaultMemosAutoSyncDebounceSeconds,
    )
  }

  override fun save(preferences: LocalUserPreferences) {
    store.putString(KEY_POSTS_TAB, preferences.postsTimeRangeTab)
    store.putString(KEY_LANGUAGE, preferences.language)
    store.putString(KEY_THEME, preferences.theme)
    store.putString(
      KEY_MEMOS_AUTO_SYNC_DEBOUNCE_SECONDS,
      preferences.memosAutoSyncDebounceSeconds.toString(),
    )
  }

  private companion object {
    const val KEY_LEGACY_TAB = "ui_time_range_tab"
    const val KEY_POSTS_TAB = "ui_posts_time_range_tab"
    const val KEY_LANGUAGE = "ui_language"
    const val KEY_THEME = "ui_theme"
    const val KEY_MEMOS_AUTO_SYNC_DEBOUNCE_SECONDS = "ui_memos_auto_sync_debounce_seconds"
  }
}
