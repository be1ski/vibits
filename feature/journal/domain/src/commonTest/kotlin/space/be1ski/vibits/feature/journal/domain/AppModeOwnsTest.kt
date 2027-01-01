package space.be1ski.vibits.feature.journal.domain

import space.be1ski.vibits.core.platform.mode.AppMode
import kotlin.test.Test
import kotlin.test.assertEquals

class AppModeOwnsTest {
  @Test
  fun `when a journal belongs to one mode then no other mode owns it`() {
    val owners = listOf("offline", "demo", "account-1", null)

    assertEquals(
      mapOf(
        AppMode.ONLINE to listOf(false, false, true, true),
        AppMode.OFFLINE to listOf(true, false, false, false),
        AppMode.DEMO to listOf(false, true, false, false),
        AppMode.NOT_SELECTED to listOf(false, false, true, true),
      ),
      AppMode.entries.associateWith { mode -> owners.map(mode::owns) },
    )
  }
}
