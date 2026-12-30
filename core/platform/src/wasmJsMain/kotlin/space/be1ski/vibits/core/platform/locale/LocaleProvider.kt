@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package space.be1ski.vibits.core.platform.locale

import kotlinx.browser.window
import org.w3c.dom.events.Event

/**
 * Uses window.__customLocale to override navigator.languages at runtime.
 * Compose reads navigator.languages again only on the languagechange event.
 */
actual class LocaleProvider {
  actual fun configureLocale(language: AppLanguage) {
    setCustomLocale(language.localeCode)
    window.dispatchEvent(Event("languagechange"))
  }
}

@Suppress("UNUSED_PARAMETER")
private fun setCustomLocale(locale: String?) {
  js("window.__customLocale = locale")
}
