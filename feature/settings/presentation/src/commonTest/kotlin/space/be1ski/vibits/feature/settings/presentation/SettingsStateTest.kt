package space.be1ski.vibits.feature.settings.presentation

import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsStateTest {
  private val answered = SettingsState(showResetConfirmation = true, hasUnsentChanges = true)

  @Test
  fun `when the unsent changes check has answered then a reset can be confirmed whatever the answer`() {
    assertTrue(answered.canConfirmReset)
    assertTrue(answered.copy(hasUnsentChanges = false).canConfirmReset)
  }

  @Test
  fun `when the unsent changes check has not answered then a reset cannot be confirmed`() {
    assertFalse(answered.copy(hasUnsentChanges = null).canConfirmReset)
  }

  @Test
  fun `when a reset runs then it cannot be confirmed again`() {
    assertFalse(answered.copy(isResetting = true).canConfirmReset)
  }

  @Test
  fun `when a reset or a connect step runs then settings are busy`() {
    assertTrue(SettingsState(isResetting = true).isBusy)
    assertTrue(SettingsState(isConnecting = true).isBusy)
    assertFalse(SettingsState(isValidating = true, showDiscardQuestion = true).isBusy)
  }

  @Test
  fun `when the confirmation is closed then a reset cannot be confirmed`() {
    assertFalse(answered.copy(showResetConfirmation = false).canConfirmReset)
  }
}
