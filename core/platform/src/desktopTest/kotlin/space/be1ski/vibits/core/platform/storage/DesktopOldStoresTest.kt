package space.be1ski.vibits.core.platform.storage

import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import space.be1ski.vibits.core.platform.test.MemoryPreferences
import space.be1ski.vibits.core.platform.test.useMemoryPreferences
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The names are written out here as version 1.9.0 had them: the test must not learn them from the code it checks. */
class DesktopOldStoresTest {
  private val originalHome = System.getProperty("user.home")
  private val originalEnvironment = System.getProperty(ENVIRONMENT)
  private val home = createTempDirectory("vibits-old-stores").toFile()
  private lateinit var root: MemoryPreferences

  @BeforeTest
  fun setUp() {
    root = useMemoryPreferences()
    System.setProperty("user.home", home.path)
    System.setProperty(ENVIRONMENT, "own")
  }

  @AfterTest
  fun tearDown() {
    System.setProperty("user.home", originalHome)
    if (originalEnvironment == null) System.clearProperty(ENVIRONMENT) else System.setProperty(ENVIRONMENT, originalEnvironment)
    home.deleteRecursively()
  }

  @Test
  fun `when the old stores are deleted then only those of the own environment go`() {
    val old = OLD_FILES.map { "${folder("own")}/$it" }
    fillBothEnvironments()
    val before = listing()
    assertTrue(before.containsAll(old + "node space.be1ski.vibits.own"), before.toString())

    delete()

    assertEquals(before - old.toSet() - "node space.be1ski.vibits.own", listing())
  }

  @Test
  fun `when the installed app deletes its old stores then those of a run from sources stay`() {
    System.clearProperty(ENVIRONMENT)
    val old = OLD_FILES.map { "${folder("prod")}/$it" }
    fillBothEnvironments()
    old.forEach { write(it) }
    root.node("space.be1ski.vibits").put("token", "installed")
    val before = listing()

    delete()

    assertEquals(before - old.toSet() - "node space.be1ski.vibits", listing())
  }

  @Test
  fun `when only one file of the database is left then it goes`() {
    OLD_FILES.forEach { name ->
      write("${folder("own")}/$name")

      delete()

      assertEquals(emptyList(), oldFolder(), name)
    }
  }

  @Test
  fun `when the old stores are deleted again then nothing changes`() {
    fillBothEnvironments()
    delete()
    val before = listing()

    delete()

    assertEquals(before, listing())
  }

  @Test
  fun `when there are no old stores then nothing is created`() {
    delete()

    assertEquals(emptyList(), home.list()?.toList())
    assertEquals(emptyList(), root.childrenNames().toList())
  }

  @Test
  fun `when one file cannot be deleted then the rest goes`() {
    OLD_FILES.forEach { stuck ->
      fillBothEnvironments()
      // A folder that is not empty stands for a file that another program holds
      File(home, "${folder("own")}/$stuck").delete()
      write("${folder("own")}/$stuck/inside")

      delete()

      assertEquals(listOf("memos.db.bak", "$stuck/inside").sorted(), oldFolder())
      assertTrue(!root.nodeExists("space.be1ski.vibits.own"))
      File(home, "${folder("own")}/$stuck").deleteRecursively()
    }
  }

  @Test
  fun `when the preferences do not reach the disk then the start goes on`() {
    fillBothEnvironments()
    root.failsToFlush = true

    delete()

    assertEquals(listOf("memos.db.bak"), oldFolder())
  }

  /** A wrong path could lead to the real stores of the user, so this looks before it deletes. */
  private fun delete() {
    val environment = System.getProperty(ENVIRONMENT) ?: "prod"
    assertEquals(File(home, folder(environment)), DesktopStoragePaths.oldDataDir().toFile())
    deleteOldStores()
  }

  private fun fillBothEnvironments() {
    listOf("own", "other").forEach { environment ->
      OLD_FILES.forEach { write("${folder(environment)}/$it") }
      write("${folder(environment)}/memos.db.bak")
      write("${folder(environment).replace("Memos-", "Vibits-")}/queue.json")
      write("Documents/Vibits-$environment/memos.json")
      root.node("space.be1ski.vibits.$environment").put("token", "old")
      root.node("vibits-$environment").put("connection", "new")
    }
    write("Documents/Vibits/memos.json")
  }

  private fun write(path: String) =
    File(home, path).run {
      parentFile.mkdirs()
      writeText(path)
    }

  private fun folder(environment: String): String {
    val system = System.getProperty("os.name").lowercase()
    val parent =
      when {
        "mac" in system -> "Library/Application Support"
        "win" in system -> "AppData/Roaming"
        else -> ".local/share"
      }
    return "$parent/Memos-$environment"
  }

  private fun oldFolder(): List<String> = listing().map { it.substringAfter("${folder("own")}/", "") }.filter { it.isNotEmpty() }

  private fun listing(): List<String> {
    val files = home.walk().filter { it.isFile }.map { it.relativeTo(home).invariantSeparatorsPath }
    return files.sorted().toList() + root.childrenNames().sorted().map { "node $it" }
  }

  private companion object {
    const val ENVIRONMENT = "vibits.env"
    val OLD_FILES = listOf("memos.db", "memos.db-wal", "memos.db-shm", "memos.db-journal", "memos.db.lck")
  }
}
