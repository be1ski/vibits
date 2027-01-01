package space.be1ski.vibits.feature.settings.data

import space.be1ski.vibits.core.platform.storage.KeyValueStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PreferencesStoreImplTest {
  @Test
  fun `when load with stored values then returns them`() {
    val store =
      FakeKeyValueStore(
        mapOf(
          "ui_posts_time_range_tab" to "QUARTERS",
          "ui_language" to "ENGLISH",
          "ui_theme" to "DARK",
          "ui_memos_auto_sync_debounce_seconds" to "45",
        ),
      )
    val preferencesStore = PreferencesStoreImpl(store)

    val result = preferencesStore.load()

    assertEquals("QUARTERS", result.postsTimeRangeTab)
    assertEquals("ENGLISH", result.language)
    assertEquals("DARK", result.theme)
    assertEquals(45, result.memosAutoSyncDebounceSeconds)
  }

  @Test
  fun `when load with empty store then returns defaults`() {
    val store = FakeKeyValueStore()
    val preferencesStore = PreferencesStoreImpl(store)

    val result = preferencesStore.load()

    assertEquals("WEEKS", result.postsTimeRangeTab)
    assertEquals("SYSTEM", result.language)
    assertEquals("SYSTEM", result.theme)
    assertEquals(5, result.memosAutoSyncDebounceSeconds)
  }

  @Test
  fun `when load with invalid debounce value then returns default`() {
    val store =
      FakeKeyValueStore(
        mapOf(
          "ui_memos_auto_sync_debounce_seconds" to "not_a_number",
        ),
      )
    val preferencesStore = PreferencesStoreImpl(store)

    val result = preferencesStore.load()

    assertEquals(5, result.memosAutoSyncDebounceSeconds)
  }

  @Test
  fun `when save then stores all values`() {
    val store = FakeKeyValueStore()
    val preferencesStore = PreferencesStoreImpl(store)
    val preferences =
      LocalUserPreferences(
        postsTimeRangeTab = "MONTHS",
        language = "RUSSIAN",
        theme = "LIGHT",
        memosAutoSyncDebounceSeconds = 60,
      )

    preferencesStore.save(preferences)

    assertEquals("MONTHS", store.data["ui_posts_time_range_tab"])
    assertEquals("RUSSIAN", store.data["ui_language"])
    assertEquals("LIGHT", store.data["ui_theme"])
    assertEquals("60", store.data["ui_memos_auto_sync_debounce_seconds"])
  }

  @Test
  fun `when save then does not write the habits tab key`() {
    val store = FakeKeyValueStore()
    val preferencesStore = PreferencesStoreImpl(store)

    preferencesStore.save(LocalUserPreferences(postsTimeRangeTab = "MONTHS"))

    assertNull(store.data["ui_habits_time_range_tab"])
    assertEquals("MONTHS", store.data["ui_posts_time_range_tab"])
  }

  @Test
  fun `when both tabs are stored then the habits key is never read`() {
    val store =
      FakeKeyValueStore(
        mapOf(
          "ui_habits_time_range_tab" to "MONTHS",
          "ui_posts_time_range_tab" to "MONTHS",
        ),
      )
    val preferencesStore = PreferencesStoreImpl(store)

    val result = preferencesStore.load()

    assertEquals("MONTHS", result.postsTimeRangeTab)
    assertTrue("ui_habits_time_range_tab" !in store.readKeys)
  }
}

internal class FakeKeyValueStore(
  initial: Map<String, String> = emptyMap(),
) : KeyValueStore {
  val data = initial.toMutableMap()
  val readKeys = mutableListOf<String>()

  override fun getString(
    key: String,
    defaultValue: String?,
  ): String? {
    readKeys += key
    return data[key] ?: defaultValue
  }

  override fun putString(
    key: String,
    value: String,
  ) {
    data[key] = value
  }

  override fun remove(key: String) {
    data.remove(key)
  }
}
