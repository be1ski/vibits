package space.be1ski.vibits.feature.auth.data.platform

import space.be1ski.vibits.core.platform.test.MemoryPreferences
import space.be1ski.vibits.core.platform.test.useMemoryPreferences
import space.be1ski.vibits.feature.auth.data.LocalCredentials
import java.util.prefs.BackingStoreException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DesktopCredentialsStoreTest {
  private val originalEnvironment = System.getProperty(ENVIRONMENT)
  private val oldPair = LocalCredentials(baseUrl = "https://old.example", token = "old-key")
  private val newPair = LocalCredentials(baseUrl = "https://new.example", token = "new-key")
  private lateinit var root: MemoryPreferences

  @BeforeTest
  fun setUp() {
    root = useMemoryPreferences()
    System.setProperty(ENVIRONMENT, "first")
  }

  @AfterTest
  fun tearDown() {
    if (originalEnvironment == null) {
      System.clearProperty(ENVIRONMENT)
    } else {
      System.setProperty(ENVIRONMENT, originalEnvironment)
    }
  }

  @Test
  fun `when a pair is saved then it is one value and a new store reads it`() {
    createCredentialsStore().save(newPair)

    val node = root.node("vibits-first")
    assertContentEquals(arrayOf("connection"), node.keys())
    assertEquals("https://new.example\nnew-key", node.get("connection", null))
    assertEquals(newPair, createCredentialsStore().load())
  }

  @Test
  fun `when a pair does not reach the disk then the same store and a new one read the old pair`() {
    val store = createCredentialsStore()
    store.save(oldPair)
    root.failsToFlush = true

    assertFailsWith<BackingStoreException> { store.save(newPair) }

    assertEquals(oldPair, store.load())
    assertEquals(oldPair, createCredentialsStore().load())
  }

  @Test
  fun `when an empty pair is saved then nothing stays stored`() {
    val store = createCredentialsStore()
    store.save(oldPair)

    store.save(LocalCredentials(baseUrl = "", token = ""))

    assertContentEquals(emptyArray(), root.node("vibits-first").keys())
  }

  @Test
  fun `when another environment has a pair then this one does not see it`() {
    createCredentialsStore().save(oldPair)

    System.setProperty(ENVIRONMENT, "second")

    assertEquals(LocalCredentials(baseUrl = "", token = ""), createCredentialsStore().load())
  }

  private companion object {
    const val ENVIRONMENT = "vibits.env"
  }
}
