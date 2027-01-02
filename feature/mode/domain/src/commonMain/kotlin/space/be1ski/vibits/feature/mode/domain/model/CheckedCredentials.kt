package space.be1ski.vibits.feature.mode.domain.model

import space.be1ski.vibits.feature.auth.domain.model.Credentials

/**
 * The pair the server has accepted, exactly as it was sent.
 * @property account whose data the server gives for it
 */
data class CheckedCredentials(
  val credentials: Credentials,
  val account: String,
)
