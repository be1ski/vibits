package space.be1ski.vibits.feature.mode.domain.model

import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.ServerUser

/**
 * The pair the server has accepted, exactly as it was sent.
 * @property user null when the server does not tell the user
 */
data class CheckedCredentials(
  val credentials: Credentials,
  val user: ServerUser?,
)
