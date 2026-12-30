package space.be1ski.vibits.feature.auth.domain.test

import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore

class FakeOnlineAccountStore(
  initial: OnlineAccount? = null,
) : OnlineAccountStore {
  var stored: OnlineAccount? = initial
    private set
  var saveFailure: Throwable? = null

  override fun load(): OnlineAccount? = stored

  override fun save(account: OnlineAccount) {
    saveFailure?.let { throw it }
    stored = account
  }

  override fun clear() {
    stored = null
  }
}
