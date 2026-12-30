package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_cancel
import space.be1ski.vibits.core.ui.test.runWideUiTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class LanguageSwitchUiTest {
  @Test
  fun `when the language is configured then content under a new key shows its strings at once`() =
    withEnglishLocale {
      runWideUiTest {
        val localeProvider = LocaleProvider()
        var language by mutableStateOf(AppLanguage.SYSTEM)
        setContent {
          key(language) { Text(stringResource(Res.string.action_cancel)) }
        }
        onNodeWithText("Cancel").assertIsDisplayed()

        localeProvider.configureLocale(AppLanguage.RUSSIAN)
        language = AppLanguage.RUSSIAN
        waitForIdle()
        onNodeWithText("Отмена").assertIsDisplayed()

        localeProvider.configureLocale(AppLanguage.SYSTEM)
        language = AppLanguage.SYSTEM
        waitForIdle()
        onNodeWithText("Cancel").assertIsDisplayed()
      }
    }
}
