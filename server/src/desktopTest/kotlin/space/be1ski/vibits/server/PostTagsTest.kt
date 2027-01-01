package space.be1ski.vibits.server

import kotlin.test.Test
import kotlin.test.assertEquals

class PostTagsTest {
  @Test
  fun `when a habit tag is stripped of its prefixes then the name is left`() {
    listOf(
      "#habits/exercise" to "exercise",
      "#habit/reading" to "reading",
      "exercise" to "exercise",
    ).forEach { (tag, name) -> assertEquals(name, tag.stripHabitPrefixes(), tag) }
  }
}
