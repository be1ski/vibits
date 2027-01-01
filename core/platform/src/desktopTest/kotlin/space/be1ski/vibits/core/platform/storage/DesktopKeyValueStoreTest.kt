package space.be1ski.vibits.core.platform.storage

import space.be1ski.vibits.core.platform.test.useMemoryPreferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopKeyValueStoreTest {
  private val originalEnvironment = System.getProperty(ENVIRONMENT)

  @BeforeTest
  fun setUp() {
    useMemoryPreferences()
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
  fun `when two environments store values then each sees only its own`() {
    storeOf("first").putString("ui_theme", "DARK")

    assertNull(storeOf("second").getString("ui_theme"))
    storeOf("second").putString("ui_theme", "LIGHT")

    assertEquals("DARK", storeOf("first").getString("ui_theme"))
    assertEquals("LIGHT", storeOf("second").getString("ui_theme"))
  }

  private fun storeOf(environment: String): KeyValueStore {
    System.setProperty(ENVIRONMENT, environment)
    return createKeyValueStore()
  }

  private companion object {
    const val ENVIRONMENT = "vibits.env"
  }
}
