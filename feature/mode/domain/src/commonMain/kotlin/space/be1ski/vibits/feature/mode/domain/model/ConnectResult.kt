package space.be1ski.vibits.feature.mode.domain.model

sealed interface ConnectResult {
  data class Connected(
    val accountChanged: Boolean,
  ) : ConnectResult

  /** This device holds the data of another account, [unsent] changes of it too. Nothing was changed, the person has to be asked. */
  data class OtherData(
    val unsent: Int,
  ) : ConnectResult

  /** The unsent changes of this device cannot be read, and nothing was changed. */
  data object Unreadable : ConnectResult

  data object Failed : ConnectResult
}
