package space.be1ski.vibits.feature.mode.presentation.action

import space.be1ski.vibits.core.elm.Action
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials

sealed interface ModeSelectionAction : Action {
  /** Quick online dialog actions. */
  sealed interface QuickOnline : ModeSelectionAction {
    data object Show : QuickOnline

    data object Dismiss : QuickOnline

    data object UseStoredCredentials : QuickOnline
  }

  /** Credentials dialog lifecycle actions. */
  sealed interface Dialog : ModeSelectionAction {
    data object Show : Dialog

    data object Dismiss : Dialog
  }

  /** Credentials input actions. */
  sealed interface Input : ModeSelectionAction {
    data class UpdateBaseUrl(
      val value: String,
    ) : Input

    data class UpdateToken(
      val value: String,
    ) : Input
  }

  /** Validation flow actions. */
  sealed interface Validation : ModeSelectionAction {
    data object Submit : Validation

    data class Succeeded(
      val validationId: Int,
      val checked: CheckedCredentials,
    ) : Validation

    data class Failed(
      val validationId: Int,
      val error: CredentialValidationError,
    ) : Validation
  }

  /** Connect step after a successful check, and its question about the data of another account. */
  sealed interface Connection : ModeSelectionAction {
    data object Connected : Connection

    data class OtherDataFound(
      val unsent: Int,
    ) : Connection

    data class Failed(
      val error: CredentialValidationError,
    ) : Connection

    data object ConfirmDiscard : Connection

    data object CancelDiscard : Connection
  }

  /** Mode selection actions. */
  sealed interface Selection : ModeSelectionAction {
    data class SelectMode(
      val mode: AppMode,
    ) : Selection

    data class Saved(
      val mode: AppMode,
    ) : Selection

    data class SaveFailed(
      val mode: AppMode,
    ) : Selection
  }

  /** The offline data of versions up to 1.9.0, which the screen hands out as a file. */
  sealed interface OldData : ModeSelectionAction {
    data object Found : OldData

    data object Save : OldData

    data class Saved(
      val file: String,
    ) : OldData

    data object SaveFailed : OldData
  }
}
