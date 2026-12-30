package space.be1ski.vibits.feature.auth.domain.model

import kotlin.time.Instant

/** The user as the server reports it. [name] is the resource name, `users/alice`. */
data class ServerUser(
  val name: String,
  val createTime: Instant?,
)
