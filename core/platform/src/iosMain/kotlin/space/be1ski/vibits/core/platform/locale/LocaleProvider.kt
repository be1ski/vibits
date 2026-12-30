package space.be1ski.vibits.core.platform.locale

import platform.Foundation.NSUserDefaults

private const val LANGUAGES_KEY = "AppleLanguages"

/**
 * Changes what `NSLocale.preferredLanguages` reports: Compose resources read the language there.
 */
actual class LocaleProvider {
  actual fun configureLocale(language: AppLanguage) {
    val defaults = NSUserDefaults.standardUserDefaults
    val localeCode = language.localeCode
    if (localeCode == null) {
      defaults.removeObjectForKey(LANGUAGES_KEY)
    } else {
      defaults.setObject(listOf(localeCode), forKey = LANGUAGES_KEY)
    }
  }
}
