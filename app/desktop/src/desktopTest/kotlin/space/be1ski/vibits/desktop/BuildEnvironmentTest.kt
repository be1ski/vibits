package space.be1ski.vibits.desktop

import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull

class BuildEnvironmentTest {
  @Test
  fun `when the app runs from sources then it is not the installed app`() {
    val original = System.clearProperty("vibits.env")
    try {
      assertEquals("prod", DesktopStoragePaths.environmentLabel())

      // What build.gradle.kts hands to the task "run"
      System.setProperty("vibits.env", assertNotNull(System.getProperty("vibits.env.of.run")))

      assertNotEquals("prod", DesktopStoragePaths.environmentLabel())
    } finally {
      if (original == null) System.clearProperty("vibits.env") else System.setProperty("vibits.env", original)
    }
  }
}
