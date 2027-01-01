package space.be1ski.vibits.core.platform.storage

import kotlin.test.Test
import kotlin.test.assertEquals

class OldWebKeysTest {
  private val old =
    listOf(
      "vibits_base_url",
      "vibits_token",
      "vibits_app_mode",
      "vibits_live_tab",
      "vibits_sync_operation_1",
      "vibits_sync_operation_5f0c",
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
  private val kept =
    listOf(
      "memos_offline_data",
      "vibits_sync_operation",
      "vibits_tokens",
      "vibits.connection",
      "vibits.app_mode",
      "vibits.live_tab",
      "vibits.online_account",
      "vibits.ui_language",
      "vibits.ui_theme",
    )

  @Test
  fun `when the old keys are deleted then the offline data and the new keys and those that only resemble them stay`() {
    val storage = (old + kept).shuffled().toMutableList()

    deleteOldWebKeys(storage.toList()) { storage -= it }

    assertEquals(kept.toSet(), storage.toSet())
  }

  @Test
  fun `when one key cannot be deleted then the others go`() {
    val storage = old.toMutableList()

    deleteOldWebKeys(storage.toList()) {
      check(it != "vibits_token") { "no access" }
      storage -= it
    }

    assertEquals(listOf("vibits_token"), storage.toList())
  }
}
