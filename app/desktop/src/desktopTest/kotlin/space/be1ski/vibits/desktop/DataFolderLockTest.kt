package space.be1ski.vibits.desktop

import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import java.io.File
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class DataFolderLockTest {
  private val home = createTempDirectory("vibits-lock").toFile()
  private val children = mutableListOf<Process>()

  @AfterTest
  fun tearDown() {
    children.forEach { it.destroyForcibly().waitFor() }
    home.deleteRecursively()
  }

  @Test
  fun `when another process works on the folder then it is taken, and free once that one has ended`() {
    val folder = home.toPath()
    val child = start(HolderOfTheLock::class.java.name, folder.toString())
    assertEquals("locked true", child.firstLine())

    assertFalse(lockDataFolder(folder, Duration.ZERO))

    child.outputStream.close()
    assertTrue(lockDataFolder(folder, 20.seconds))
    assertTrue(child.waitFor(20, TimeUnit.SECONDS))
  }

  @Test
  fun `when the app runs already then a second one says so and ends before it opens its data`() {
    val folder = withHome { DesktopStoragePaths.appDataDir() }
    assertTrue(folder.startsWith(home.toPath()), "$folder is not in the home of the test")
    val holder = start(HolderOfTheLock::class.java.name, folder.toString())
    assertEquals("locked true", holder.firstLine())

    val second = start("space.be1ski.vibits.desktop.DesktopMainKt")

    assertTrue(second.waitFor(20, TimeUnit.SECONDS))
    val said = second.errorReader().readText()
    // Nothing after it: an app that goes on fails here for want of a screen, and ends with 1 as well
    assertEquals("Vibits is already running and works on $folder", said.trim().lines().last())
    assertEquals(1, second.exitValue())
    assertEquals(
      listOf("vibits.lock"),
      home
        .walk()
        .filter { it.isFile }
        .map { it.name }
        .toList(),
    )
  }

  /** A child that never says anything must fail the test and not hold it. */
  private fun Process.firstLine(): String? = CompletableFuture.supplyAsync { inputReader().readLine() }.get(20, TimeUnit.SECONDS)

  /** In a home of its own and without a screen: a second process that is let in must reach nothing of the user. */
  private fun start(
    mainClass: String,
    vararg arguments: String,
  ): Process {
    val java = File(System.getProperty("java.home"), "bin/java").path
    val properties =
      mapOf(
        "user.home" to home.path,
        "vibits.env" to ENVIRONMENT,
        "java.awt.headless" to "true",
        "java.util.prefs.PreferencesFactory" to "space.be1ski.vibits.core.platform.test.MemoryPreferencesFactory",
      ).map { (name, value) -> "-D$name=$value" }
    val command = listOf(java) + properties + listOf("-cp", System.getProperty("java.class.path"), mainClass) + arguments
    return ProcessBuilder(command).start().also { children += it }
  }

  private fun withHome(block: () -> Path): Path {
    val original = listOf("user.home", "vibits.env").associateWith { System.getProperty(it) }
    System.setProperty("user.home", home.path)
    System.setProperty("vibits.env", ENVIRONMENT)
    return try {
      block()
    } finally {
      original.forEach { (name, value) -> if (value == null) System.clearProperty(name) else System.setProperty(name, value) }
    }
  }

  private companion object {
    const val ENVIRONMENT = "lock-test"
  }
}

/** The main class of a process that holds the lock until its input ends. */
internal object HolderOfTheLock {
  @JvmStatic
  fun main(arguments: Array<String>) {
    println("locked ${lockDataFolder(Path.of(arguments.single()), Duration.ZERO)}")
    System.`in`.readAllBytes()
  }
}
