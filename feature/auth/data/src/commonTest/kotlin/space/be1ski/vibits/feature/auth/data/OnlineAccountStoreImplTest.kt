package space.be1ski.vibits.feature.auth.data

import space.be1ski.vibits.core.platform.storage.KeyValueStore
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class OnlineAccountStoreImplTest {
  private val keyValueStore = FakeKeyValueStore()
  private val store = OnlineAccountStoreImpl(keyValueStore)
  private val account =
    OnlineAccount("https://a.example", ServerUser("users/alice", Instant.parse("2026-01-02T03:04:05.678Z")))

  @Test
  fun `when an account is saved then load gives it back`() {
    store.save(account)

    assertEquals(account, store.load())
  }

  @Test
  fun `when an account without a creation time is saved then load gives it back`() {
    val withoutTime = OnlineAccount("https://a.example", ServerUser("users/alice", createTime = null))

    store.save(withoutTime)

    assertEquals(withoutTime, store.load())
  }

  @Test
  fun `when an account is saved then exactly one key is written`() {
    store.save(account)

    assertEquals<Map<String, String>>(
      mapOf("online_account" to "https://a.example\nusers/alice\n2026-01-02T03:04:05.678Z"),
      keyValueStore.data,
    )
  }

  @Test
  fun `when the account is cleared then load gives nothing and no key is left`() {
    store.save(account)

    store.clear()

    assertNull(store.load())
    assertEquals(emptySet<String>(), keyValueStore.data.keys)
  }

  @Test
  fun `when nothing is stored then load gives nothing`() {
    assertNull(store.load())
  }

  @Test
  fun `when the stored text is not an account then load gives nothing`() {
    listOf(
      "https://a.example",
      "https://a.example\nusers/alice\nsoon",
      "https://a.example\nusers/alice\nsecond line of the name\n2026-01-02T03:04:05Z",
    ).forEach { text ->
      keyValueStore.data["online_account"] = text

      assertNull(store.load(), text)
    }
  }
}

private class FakeKeyValueStore : KeyValueStore {
  val data = mutableMapOf<String, String>()

  override fun getString(
    key: String,
    defaultValue: String?,
  ): String? = data[key] ?: defaultValue

  override fun putString(
    key: String,
    value: String,
  ) {
    data[key] = value
  }

  override fun remove(key: String) {
    data.remove(key)
  }
}
