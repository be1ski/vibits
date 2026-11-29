package space.be1ski.vibits.feature.settings.data

import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class PreferencesRepositoryImplTest {
  @Test
  fun `when load with valid values then parses correctly`() {
    val store =
      FakePreferencesStore(
        LocalUserPreferences(
          postsTimeRangeTab = "QUARTERS",
          language = "ENGLISH",
          theme = "DARK",
          memosAutoSyncDebounceSeconds = 45,
        ),
      )
    val repository = PreferencesRepositoryImpl(store)

    val result = repository.load()

    assertEquals(TimeRangeTab.QUARTERS, result.postsTimeRangeTab)
    assertEquals(AppLanguage.ENGLISH, result.language)
    assertEquals(AppTheme.DARK, result.theme)
    assertEquals(45.seconds, result.memosAutoSyncDebounceDuration)
  }

  @Test
  fun `when postsTimeRangeTab is invalid then defaults to WEEKS`() {
    val store =
      FakePreferencesStore(
        LocalUserPreferences(
          postsTimeRangeTab = "GARBAGE",
          language = "SYSTEM",
          theme = "SYSTEM",
        ),
      )
    val repository = PreferencesRepositoryImpl(store)

    val result = repository.load()

    assertEquals(TimeRangeTab.WEEKS, result.postsTimeRangeTab)
  }

  @Test
  fun `when language is invalid then defaults to SYSTEM`() {
    val store =
      FakePreferencesStore(
        LocalUserPreferences(
          postsTimeRangeTab = "WEEKS",
          language = "UNKNOWN_LANG",
          theme = "SYSTEM",
        ),
      )
    val repository = PreferencesRepositoryImpl(store)

    val result = repository.load()

    assertEquals(AppLanguage.SYSTEM, result.language)
  }

  @Test
  fun `when theme is invalid then defaults to SYSTEM`() {
    val store =
      FakePreferencesStore(
        LocalUserPreferences(
          postsTimeRangeTab = "WEEKS",
          language = "SYSTEM",
          theme = "INVALID_THEME",
        ),
      )
    val repository = PreferencesRepositoryImpl(store)

    val result = repository.load()

    assertEquals(AppTheme.SYSTEM, result.theme)
  }

  @Test
  fun `when all values are invalid then defaults to all defaults`() {
    val store =
      FakePreferencesStore(
        LocalUserPreferences(
          postsTimeRangeTab = "Y",
          language = "Z",
          theme = "W",
          memosAutoSyncDebounceSeconds = -1,
        ),
      )
    val repository = PreferencesRepositoryImpl(store)

    val result = repository.load()

    assertEquals(TimeRangeTab.WEEKS, result.postsTimeRangeTab)
    assertEquals(AppLanguage.SYSTEM, result.language)
    assertEquals(AppTheme.SYSTEM, result.theme)
    assertEquals(5.seconds, result.memosAutoSyncDebounceDuration)
  }

  @Test
  fun `when both tabs stored as MONTHS then only the posts tab is loaded`() {
    val keyValueStore =
      FakeKeyValueStore(
        mapOf(
          "ui_habits_time_range_tab" to "MONTHS",
          "ui_posts_time_range_tab" to "MONTHS",
          "prefs_migrated_v1" to "1",
        ),
      )
    val repository = PreferencesRepositoryImpl(PreferencesStoreImpl(keyValueStore))

    val result = repository.load()

    assertEquals(UserPreferences(postsTimeRangeTab = TimeRangeTab.MONTHS), result)
  }

  @Test
  fun `when save then serializes preferences to local format`() {
    val store = FakePreferencesStore()
    val repository = PreferencesRepositoryImpl(store)
    val preferences =
      UserPreferences(
        postsTimeRangeTab = TimeRangeTab.MONTHS,
        language = AppLanguage.RUSSIAN,
        theme = AppTheme.LIGHT,
        memosAutoSyncDebounceDuration = 90.seconds,
      )

    repository.save(preferences)

    assertEquals("MONTHS", store.saved?.postsTimeRangeTab)
    assertEquals("RUSSIAN", store.saved?.language)
    assertEquals("LIGHT", store.saved?.theme)
    assertEquals(90, store.saved?.memosAutoSyncDebounceSeconds)
  }
}

private class FakePreferencesStore(
  private val initial: LocalUserPreferences =
    LocalUserPreferences(
      postsTimeRangeTab = "WEEKS",
      language = "SYSTEM",
      theme = "SYSTEM",
    ),
) : PreferencesStore {
  var saved: LocalUserPreferences? = null
    private set

  override fun load(): LocalUserPreferences = initial

  override fun save(preferences: LocalUserPreferences) {
    saved = preferences
  }
}
