package space.be1ski.vibits.feature.homescreen.presentation.view

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.msg_fill_all_fields
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class StringEscapesTest {
  @Test
  fun `when an Uzbek text has an apostrophe then it is loaded without a backslash`() {
    val previous = Locale.getDefault()
    Locale.setDefault(Locale.forLanguageTag("uz"))
    try {
      assertEquals("Barcha maydonlarni to'ldiring", runBlocking { getString(Res.string.msg_fill_all_fields) })
    } finally {
      Locale.setDefault(previous)
    }
  }
}
