package space.be1ski.vibits.feature.mode.domain.model

sealed interface ConnectResult {
  data class Connected(
    val accountChanged: Boolean,
  ) : ConnectResult

  /** The unsent changes belong to another account. Nothing was changed, the user has to be asked. */
  data object UnsentChanges : ConnectResult

  data object Failed : ConnectResult
}
