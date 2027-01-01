package space.be1ski.vibits.feature.mode.domain.model

import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.ServerUser

/**
 * The pair the server has accepted, exactly as it was sent.
 * @property account whose data the Vibits server gives for it
 * @property user the same of a Memos server, null when it does not tell the user
 */
data class CheckedCredentials(
  val credentials: Credentials,
  val account: String?,
  val user: ServerUser? = null,
)
