package space.be1ski.vibits.feature.homescreen.presentation.view

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.format_conflicts_detected
import space.be1ski.vibits.core.strings.generated.format_memos_count
import kotlin.test.Test
import kotlin.test.assertEquals

class EnglishPluralsTest {
  @Test
  fun `when the app does not have the system language then every count reads as the plural`() =
    assertEquals(listOf("1 memos", "2 memos", "5 memos"), memoCounts("fil-PH"))

  @Test
  fun `when the app does not have the system language then the conflict text fits any number`() =
    assertEquals(
      "1 conflict(s) detected",
      withLocale("fil-PH") { runBlocking { getPluralString(Res.plurals.format_conflicts_detected, 1, 1) } },
    )

  @Test
  fun `when the system language is English then one memo is singular in every region`() =
    listOf("en", "en-US", "en-GB").forEach { languageTag ->
      assertEquals(listOf("1 memo", "2 memos", "5 memos"), memoCounts(languageTag), languageTag)
    }

  private fun memoCounts(languageTag: String): List<String> =
    withLocale(languageTag) {
      runBlocking { listOf(1, 2, 5).map { getPluralString(Res.plurals.format_memos_count, it, it) } }
    }
}
