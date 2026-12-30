package space.be1ski.vibits.feature.auth.domain.model

/** The account the online data belongs to. [baseUrl] is normalized by the caller. */
data class OnlineAccount(
  val baseUrl: String,
  val user: ServerUser,
)

/** Whether the data of [stored] and [storedCredentials] belongs to [user] at [credentials]. */
fun isSameAccount(
  stored: OnlineAccount?,
  storedCredentials: Credentials,
  credentials: Credentials,
  user: ServerUser?,
): Boolean {
  val address = credentials.baseUrl.normalizeBaseUrl()
  return if (stored != null && user != null) {
    stored.baseUrl.normalizeBaseUrl() == address && stored.user.isSameUser(user)
  } else {
    storedCredentials.baseUrl.normalizeBaseUrl() == address && storedCredentials.token.trim() == credentials.token.trim()
  }
}

/** A user deleted and created again under the same name is another one. An unknown time of creation tells nothing. */
fun ServerUser.isSameUser(other: ServerUser): Boolean =
  name == other.name && (createTime == null || other.createTime == null || createTime == other.createTime)
