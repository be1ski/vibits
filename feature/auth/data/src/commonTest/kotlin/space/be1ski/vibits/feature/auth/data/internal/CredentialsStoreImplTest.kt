package space.be1ski.vibits.feature.auth.data.internal

import space.be1ski.vibits.feature.auth.data.LocalCredentials
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CredentialsStoreImplTest {
  private val stored = FakeStoredValue()
  private val store = CredentialsStoreImpl(stored)
  private val noPair = LocalCredentials(baseUrl = "", token = "")
  private val oldPair = LocalCredentials(baseUrl = "https://old.example", token = "old-key")
  private val newPair = LocalCredentials(baseUrl = "https://new.example", token = "new-key")

  @Test
  fun `when a pair is saved then it is one write and load gives it back`() {
    store.save(newPair)

    assertEquals(listOf<String?>("https://new.example\nnew-key"), stored.writes)
    assertEquals(newPair, store.load())
  }

  @Test
  fun `when nothing is stored then there is no pair`() {
    assertEquals(noPair, store.load())
  }

  @Test
  fun `when the stored value does not read then there is no pair`() {
    listOf(
      "",
      "https://a.example",
      "https://a.example\n",
      "https://a.example\n ",
      "\nkey",
      " \nkey",
      "https://a.example\nkey\nthird line",
    ).forEach { value ->
      stored.memory = value

      assertEquals(noPair, store.load(), "'$value'")
    }
  }

  @Test
  fun `when a pair without an address or a key is saved then the value is removed`() {
    listOf(
      noPair,
      oldPair.copy(token = " "),
      oldPair.copy(baseUrl = ""),
    ).forEach { pair ->
      store.save(oldPair)

      store.save(pair)

      assertNull(stored.disk)
      assertEquals(noPair, store.load())
    }
  }

  @Test
  fun `when a write fails then the old pair stays and the failure goes on`() {
    store.save(oldPair)
    stored.failures = 1

    val failure = assertFailsWith<IllegalStateException> { store.save(newPair) }

    assertEquals("write 2", failure.message)
    assertEquals(oldPair, store.load())
    assertEquals("https://old.example\nold-key", stored.disk)
  }

  @Test
  fun `when putting the old pair back fails too then it still reads and the first failure goes on`() {
    store.save(oldPair)
    stored.failures = 2

    val failure = assertFailsWith<IllegalStateException> { store.save(newPair) }

    assertEquals("write 2", failure.message)
    assertEquals(listOf<String?>("write 3"), failure.suppressedExceptions.map { it.message })
    assertEquals(oldPair, store.load())
    assertEquals("https://old.example\nold-key", stored.disk)
  }

  @Test
  fun `when the first write of all fails then there is no pair`() {
    stored.failures = 1

    assertFailsWith<IllegalStateException> { store.save(newPair) }

    assertEquals(noPair, store.load())
    assertNull(stored.disk)
  }
}

/** Like the preferences of Android: a write that fails has changed the memory already. */
private class FakeStoredValue : StoredValue {
  var memory: String? = null
  var disk: String? = null
  var failures = 0
  val writes = mutableListOf<String?>()

  override fun read(): String? = memory

  override fun write(value: String?) {
    writes += value
    memory = value
    if (failures > 0) {
      failures--
      error("write ${writes.size}")
    }
    disk = value
  }
}
