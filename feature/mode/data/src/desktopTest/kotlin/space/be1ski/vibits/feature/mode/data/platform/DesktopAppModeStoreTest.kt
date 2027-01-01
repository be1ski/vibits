package space.be1ski.vibits.feature.mode.data.platform

import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.MemoryPreferences
import space.be1ski.vibits.core.platform.test.useMemoryPreferences
import space.be1ski.vibits.feature.mode.data.LocalAppMode
import java.util.prefs.BackingStoreException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopAppModeStoreTest {
  private val originalEnvironment = System.getProperty(ENVIRONMENT)
  private lateinit var root: MemoryPreferences

  @BeforeTest
  fun setUp() {
    root = useMemoryPreferences()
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
  fun `when a mode is saved then a new store reads it`() {
    AppMode.entries.forEach { mode ->
      storeOf("first").save(LocalAppMode(mode))
      assertEquals(mode, storeOf("first").load().mode)
    }
  }

  @Test
  fun `when a mode is waited for then it is on the disk`() {
    AppMode.entries.forEach { mode ->
      storeOf("first").saveOnDisk(LocalAppMode(mode))

      val node = root.node("vibits-first") as MemoryPreferences
      assertEquals(mode.name.takeIf { mode != AppMode.NOT_SELECTED }, node.onDisk["app_mode"])
      assertEquals(mode, storeOf("first").load().mode)
    }
  }

  @Test
  fun `when two environments save modes then they do not see each other`() {
    storeOf("first").save(LocalAppMode(AppMode.OFFLINE))

    assertEquals(AppMode.NOT_SELECTED, storeOf("second").load().mode)
    storeOf("second").save(LocalAppMode(AppMode.DEMO))

    assertEquals(AppMode.OFFLINE, storeOf("first").load().mode)
    assertEquals(AppMode.DEMO, storeOf("second").load().mode)
  }

  @Test
  fun `when the mode is reset then nothing stays stored`() {
    storeOf("first").save(LocalAppMode(AppMode.OFFLINE))
    storeOf("second").save(LocalAppMode(AppMode.DEMO))
    assertTrue("app_mode" in root.node("vibits-first").keys())

    storeOf("first").save(LocalAppMode(AppMode.NOT_SELECTED))

    assertFalse("app_mode" in root.node("vibits-first").keys())
    assertEquals(AppMode.NOT_SELECTED, storeOf("first").load().mode)
    assertEquals(AppMode.DEMO, storeOf("second").load().mode)
  }

  @Test
  fun `when the disk does not take a mode that nobody waits for then it holds while the app runs`() {
    root.failsToFlush = true

    AppMode.entries.forEach { mode ->
      storeOf("first").save(LocalAppMode(mode))

      assertEquals(mode, storeOf("first").load().mode)
    }
  }

  @Test
  fun `when the disk does not take a mode that is waited for then it throws`() {
    val store = storeOf("first")
    root.failsToFlush = true

    AppMode.entries.forEach { mode ->
      assertFailsWith<BackingStoreException>(mode.name) { store.saveOnDisk(LocalAppMode(mode)) }
    }
  }

  private fun storeOf(environment: String): AppModeStore {
    System.setProperty(ENVIRONMENT, environment)
    return createAppModeStore()
  }

  private companion object {
    const val ENVIRONMENT = "vibits.env"
  }
}
