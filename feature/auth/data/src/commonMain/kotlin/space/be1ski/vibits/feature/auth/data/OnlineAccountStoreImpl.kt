package space.be1ski.vibits.feature.auth.data

import space.be1ski.vibits.core.platform.storage.KeyValueStore
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore
import kotlin.time.Instant

/** One value with three lines: address, name and creation time, the last one empty if it is unknown. */
class OnlineAccountStoreImpl(
  private val store: KeyValueStore,
) : OnlineAccountStore {
  override fun load(): OnlineAccount? {
    val lines = store.getString(KEY_ONLINE_ACCOUNT)?.split('\n')?.takeIf { it.size == LINE_COUNT } ?: return null
    val (baseUrl, name, createTime) = lines
    val user =
      if (createTime.isEmpty()) {
        ServerUser(name, createTime = null)
      } else {
        Instant.parseOrNull(createTime)?.let { ServerUser(name, it) }
      }
    return user?.let { OnlineAccount(baseUrl, it) }
  }

  override fun save(account: OnlineAccount) {
    val user = account.user
    store.putString(KEY_ONLINE_ACCOUNT, "${account.baseUrl}\n${user.name}\n${user.createTime ?: ""}")
  }

  override fun clear() {
    store.remove(KEY_ONLINE_ACCOUNT)
  }

  private companion object {
    const val KEY_ONLINE_ACCOUNT = "online_account"
    const val LINE_COUNT = 3
  }
}
