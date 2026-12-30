package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ExperimentalTestApi
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ResolveDarkThemeUiTest {
  @Test
  fun `when the theme is Light or Dark then the system theme is not asked`() {
    assertEquals(Resolved(dark = false, systemAsked = false), resolve(AppTheme.LIGHT, systemDark = true))
    assertEquals(Resolved(dark = true, systemAsked = false), resolve(AppTheme.DARK, systemDark = false))
  }

  @Test
  fun `when the theme is System then the system theme is used`() {
    assertEquals(Resolved(dark = true, systemAsked = true), resolve(AppTheme.SYSTEM, systemDark = true))
    assertEquals(Resolved(dark = false, systemAsked = true), resolve(AppTheme.SYSTEM, systemDark = false))
  }

  private data class Resolved(
    val dark: Boolean,
    val systemAsked: Boolean,
  )

  private fun resolve(
    theme: AppTheme,
    systemDark: Boolean,
  ): Resolved {
    var systemAsked = false
    var resolved = false
    runCompactUiTest {
      setContent {
        resolved =
          resolveDarkTheme(theme) {
            systemAsked = true
            systemDark
          }
      }
      waitForIdle()
    }
    return Resolved(resolved, systemAsked)
  }
}
