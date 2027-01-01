package space.be1ski.vibits.feature.feed.presentation.view

import java.util.Locale
import java.util.TimeZone

/** The language and the zone the texts of the views depend on, as the computer has them, or as a test sets them. */
internal class Surroundings {
  private val locale = Locale.getDefault()
  private val zone = TimeZone.getDefault()

  fun set(language: String) {
    Locale.setDefault(Locale.forLanguageTag(language))
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
  }

  fun restore() {
    Locale.setDefault(locale)
    TimeZone.setDefault(zone)
  }
}
