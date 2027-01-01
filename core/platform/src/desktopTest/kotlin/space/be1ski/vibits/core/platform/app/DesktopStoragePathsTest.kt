package space.be1ski.vibits.core.platform.app

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DesktopStoragePathsTest {
  private val versionProperty = "vibits.version"
  private val envProperty = "vibits.env"
  private val originalVersion = System.getProperty(versionProperty)
  private val originalEnvironment = System.getProperty(envProperty)
  private val originalHome = System.getProperty("user.home")
  private val temporaryHome = createTempDirectory("vibits-storage-paths").toFile()

  @BeforeTest
  fun useTemporaryHome() {
    System.setProperty("user.home", temporaryHome.path)
  }

  @AfterTest
  fun cleanup() {
    restore(versionProperty, originalVersion)
    restore(envProperty, originalEnvironment)
    System.setProperty("user.home", originalHome)
    temporaryHome.deleteRecursively()
  }

  @Test
  fun `when version property is set then appVersion returns it`() {
    System.setProperty(versionProperty, "1.2.3")

    val version = DesktopStoragePaths.appVersion()

    assertEquals("1.2.3", version)
  }

  @Test
  fun `when version property is blank then appVersion returns dev`() {
    System.setProperty(versionProperty, "   ")

    val version = DesktopStoragePaths.appVersion()

    assertEquals("dev", version)
  }

  @Test
  fun `when no environment set then preferencesNode is the one of the installed app`() {
    System.clearProperty(envProperty)

    assertEquals("vibits-prod", DesktopStoragePaths.preferencesNode())
  }

  @Test
  fun `when environment is dev then preferencesNode includes suffix`() {
    System.setProperty(envProperty, "dev")

    assertEquals("vibits-dev", DesktopStoragePaths.preferencesNode())
  }

  @Test
  fun `when environment has whitespace then preferencesNode trims and lowercases`() {
    System.setProperty(envProperty, "  DEV  ")

    assertEquals("vibits-dev", DesktopStoragePaths.preferencesNode())
  }

  @Test
  fun `when environment is not set, blank or prod then appDataDir is the folder of the installed app`() {
    System.clearProperty(envProperty)
    assertCreatedFolder("Vibits-prod")

    listOf("", "   ", "prod", " PROD ").forEach { environment ->
      System.setProperty(envProperty, environment)

      assertCreatedFolder("Vibits-prod")
    }
  }

  @Test
  fun `when environment is dev then appDataDir is a folder of its own`() {
    System.setProperty(envProperty, "dev")

    assertCreatedFolder("Vibits-dev")
  }

  @Test
  fun `when environment is not one plain name then nothing is opened`() {
    listOf("prod/", "./prod", "prod.", "..", "team/qa", "a\\b", "a b").forEach { environment ->
      System.setProperty(envProperty, environment)

      assertFailsWith<IllegalArgumentException>(environment) { DesktopStoragePaths.appDataDir() }
      assertFailsWith<IllegalArgumentException>(environment) { DesktopStoragePaths.oldDataDir() }
      assertFailsWith<IllegalArgumentException>(environment) { DesktopStoragePaths.oldPreferencesNode() }
    }
    assertEquals(emptyList(), temporaryHome.list()?.toList())
  }

  @Test
  fun `when no environment set then environmentLabel returns prod`() {
    System.clearProperty(envProperty)

    val label = DesktopStoragePaths.environmentLabel()

    assertEquals("prod", label)
  }

  @Test
  fun `when environment is staging then environmentLabel returns staging`() {
    System.setProperty(envProperty, "staging")

    val label = DesktopStoragePaths.environmentLabel()

    assertEquals("staging", label)
  }

  @Test
  fun `when databasePath called then returns path ending with memos db`() {
    val path = DesktopStoragePaths.databasePath()

    assertTrue(path.endsWith("memos.db"))
  }

  @Test
  fun `when environment is set then databasePath includes environment in path`() {
    System.setProperty(envProperty, "test")

    val path = DesktopStoragePaths.databasePath()

    assertTrue(path.contains("Memos-test"))
  }

  @Test
  fun `when no environment set then databasePath includes prod in path`() {
    System.clearProperty(envProperty)

    val path = DesktopStoragePaths.databasePath()

    assertTrue(path.contains("Memos-prod"))
  }

  @Test
  fun `when databasePath called then uses OS-specific app data directory`() {
    val path = DesktopStoragePaths.databasePath()
    val osName = System.getProperty("os.name").lowercase()

    when {
      osName.contains("mac") -> assertTrue(path.contains("Library/Application Support"))
      osName.contains("win") -> assertTrue(path.contains("AppData"))
      else -> assertTrue(path.contains(".local/share"))
    }
  }

  @Test
  fun `when environment is not set, blank or prod then offlineMemosPath is the file of the release`() {
    System.clearProperty(envProperty)
    assertEquals(File(temporaryHome, "Documents/Vibits/memos.json").path, DesktopStoragePaths.offlineMemosPath())

    listOf("", "   ", "prod", " PROD ").forEach { environment ->
      System.setProperty(envProperty, environment)

      assertEquals(File(temporaryHome, "Documents/Vibits/memos.json").path, DesktopStoragePaths.offlineMemosPath(), "'$environment'")
    }
  }

  @Test
  fun `when environment is dev then offlineMemosPath is in a folder of its own`() {
    System.setProperty(envProperty, "dev")

    assertEquals(File(temporaryHome, "Documents/Vibits-dev/memos.json").path, DesktopStoragePaths.offlineMemosPath())
  }

  @Test
  fun `when offlineMemosPath called then creates no folder`() {
    System.setProperty(envProperty, "dev")

    DesktopStoragePaths.offlineMemosPath()

    assertEquals(emptyList(), temporaryHome.list()?.toList())
  }

  private fun assertCreatedFolder(name: String) {
    val folder = DesktopStoragePaths.appDataDir().toFile()

    assertEquals(name, folder.name)
    assertTrue(folder.startsWith(temporaryHome), "$folder is not in the home of the test")
    assertTrue(folder.isDirectory)
  }

  private fun restore(
    property: String,
    value: String?,
  ) {
    if (value == null) System.clearProperty(property) else System.setProperty(property, value)
  }
}
