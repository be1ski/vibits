package space.be1ski.vibits.core.platform.locale

expect class LocaleProvider() {
  /** Content composed after the call uses [language]; content already on screen has to be composed anew. */
  fun configureLocale(language: AppLanguage)
}
