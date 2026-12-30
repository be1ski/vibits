package space.be1ski.vibits.core.platform.locale

import space.be1ski.vibits.core.platform.app.AndroidContextHolder
import java.util.Locale

actual class LocaleProvider {
  actual fun configureLocale(language: AppLanguage) {
    val locale = language.localeCode?.let { Locale.forLanguageTag(it) } ?: systemLocale()
    Locale.setDefault(locale)
  }

  /** Android keeps the best match for the app first here, and [Locale.setDefault] does not change it. */
  private fun systemLocale(): Locale = AndroidContextHolder.context.resources.configuration.locales[0]
}
