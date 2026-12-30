package space.be1ski.vibits.feature.mode.presentation.action

import space.be1ski.vibits.core.elm.Action
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials

sealed interface ModeSelectionAction : Action {
  /** Stored credentials detection actions. */
  sealed interface StoredCredentials : ModeSelectionAction {
    val isKeychainAvailable: Boolean

    data class Found(
      override val isKeychainAvailable: Boolean,
    ) : StoredCredentials

    data class NotFound(
      override val isKeychainAvailable: Boolean,
    ) : StoredCredentials
  }

  /** Keychain restore actions. */
  sealed interface Keychain : ModeSelectionAction {
    data object Restore : Keychain

    data class Loaded(
      val baseUrl: String,
      val token: String,
    ) : Keychain

    data object NotFound : Keychain
  }

  /** Quick online dialog actions. */
  sealed interface QuickOnline : ModeSelectionAction {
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
      val checked: CheckedCredentials,
    ) : Validation

    data object Failed : Validation
  }

  /** Connect step after a successful check, and its question about unsent changes. */
  sealed interface Connection : ModeSelectionAction {
    data object Connected : Connection

    data object UnsentChangesFound : Connection

    data object Failed : Connection

    data object ConfirmDiscard : Connection

    data object CancelDiscard : Connection
  }

  /** Mode selection actions. */
  sealed interface Selection : ModeSelectionAction {
    data class SelectMode(
      val mode: AppMode,
    ) : Selection
  }
}
