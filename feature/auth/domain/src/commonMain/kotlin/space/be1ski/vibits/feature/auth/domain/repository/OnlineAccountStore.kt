package space.be1ski.vibits.feature.auth.domain.repository

import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount

/** Whose the online cache and the send queue are. Describes the data, not the token, so it is kept apart from the credentials. */
interface OnlineAccountStore {
  fun load(): OnlineAccount?

  fun save(account: OnlineAccount)

  fun clear()
}
