package space.be1ski.vibits.feature.mode.presentation.effect

import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials

sealed interface ModeSelectionEffect {
  /**
   * Commands handled by ModeSelectionEffectHandler (async operations).
   */
  sealed interface Command : ModeSelectionEffect {
    sealed interface Credentials : Command

    sealed interface Mode : Command

    sealed interface OldData : Command

    data object InitializeFromLocalConfig : Credentials

    data class UseStoredCredentialsWithValidation(
      val validationId: Int,
    ) : Credentials

    data class ValidateCredentials(
      val baseUrl: String,
      val token: String,
      val validationId: Int,
    ) : Credentials

    data class Connect(
      val checked: CheckedCredentials,
      val dropCopy: Boolean,
    ) : Credentials

    data class SaveMode(
      val mode: AppMode,
    ) : Mode

    data object LookForOldData : OldData

    data object SaveOldData : OldData
  }

  /**
   * Notifications observed by AppRoot for cross-feature coordination.
   */
  sealed interface Notification : ModeSelectionEffect {
    data class ModeSelected(
      val mode: AppMode,
    ) : Notification
  }
}
