package space.be1ski.vibits.core.platform.locale

import java.util.Locale

actual class LocaleProvider {
  private val originalSystemLocale: Locale = Locale.getDefault()

  actual fun configureLocale(language: AppLanguage) {
    val locale = language.localeCode?.let { Locale.forLanguageTag(it) } ?: originalSystemLocale
    Locale.setDefault(locale)
  }
}
