package space.be1ski.vibits.desktop

import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class BuildEnvironmentTest {
  @Test
  fun `when the app runs from sources then it is not the installed app`() {
    val build = File("build.gradle.kts").readText()
    val names = Regex("""systemProperty\("([^"]+)",""").findAll(build).map { it.groupValues[1] }.toList()
    val (chosenBy, environment) =
      Regex("""val vibitsEnv = providers\.systemProperty\("([^"]+)"\)\.getOrElse\("([^"]*)"\)""").find(build)?.destructured
        ?: error("build.gradle.kts gives no default environment")
    val handedOverAs =
      Regex("""systemProperty\("([^"]+)", vibitsEnv\)""").find(build)?.groupValues?.get(1)
        ?: error("build.gradle.kts does not hand the environment over")
    val original = names.associateWith { System.getProperty(it) }

    try {
      names.forEach { System.clearProperty(it) }
      assertEquals("prod", DesktopStoragePaths.environmentLabel())

      System.setProperty(handedOverAs, environment)

      assertEquals(chosenBy, handedOverAs)
      assertEquals("dev", environment)
      assertEquals(environment, DesktopStoragePaths.environmentLabel())
      assertNotEquals("prod", DesktopStoragePaths.environmentLabel())
    } finally {
      original.forEach { (name, value) ->
        if (value == null) System.clearProperty(name) else System.setProperty(name, value)
      }
    }
  }
}
