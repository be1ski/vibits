package space.be1ski.vibits.core.platform.storage

import kotlinx.coroutines.test.runTest
import org.junit.Assume.assumeTrue
import java.io.File
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The path is written out as version 1.9.0 had it: the test must not learn it from the code it checks. */
class DesktopOldOfflineDataTest {
  private val properties = listOf("user.home", "vibits.env").associateWith { System.getProperty(it) }
  private val home = createTempDirectory("vibits-old-offline").toFile()
  private val file = File(home, "Documents/Vibits/memos.json")
  private val data = createOldOfflineData()

  @BeforeTest
  fun setUp() {
    System.setProperty("user.home", home.path)
    System.clearProperty("vibits.env")
  }

  @AfterTest
  fun tearDown() {
    properties.forEach { (key, value) -> if (value == null) System.clearProperty(key) else System.setProperty(key, value) }
    home.deleteRecursively()
  }

  @Test
  fun `when the file is a text then it comes out as it lies, JSON or not, and nothing changes`() =
    runTest {
      listOf(
        "{\n    \"memos\": [\n        {\n            \"name\": \"memos/1\",\n            \"content\": \"Снег 🌨\"\n        }\n    ]\n}",
        "{\"memos\":[{\"name\":\"memos/1\",\"content\":\"cut o",
        "\uFEFFnot JSON \u0000 at all\r\n\n",
      ).forEach { text ->
        write(text.encodeToByteArray())
        val changed = file.lastModified()

        assertEquals(true, data.isThere(), text)
        assertEquals(text, data.text())

        assertContentEquals(text.encodeToByteArray(), file.readBytes())
        assertEquals(changed, file.lastModified())
        assertEquals(listOf("memos.json"), file.parentFile.list()?.toList())
      }
    }

  @Test
  fun `when one byte is no UTF-8 then the file is there, does not read and stays`() =
    runTest {
      val bytes = "{\"memos\":[]}".encodeToByteArray().also { it[3] = 0xFF.toByte() }
      write(bytes)

      assertEquals(true, data.isThere())
      assertFailsWith<CharacterCodingException> { data.text() }

      assertContentEquals(bytes, file.readBytes())
    }

  @Test
  fun `when a folder has its name then it is there and does not read`() =
    runTest {
      File(file, "inside").mkdirs()

      assertEquals(true, data.isThere())
      assertFailsWith<IOException> { data.text() }

      assertEquals(listOf("inside"), file.list()?.toList())
    }

  @Test
  fun `when there is none then the look says so, a read fails and no folder is made`() =
    runTest {
      assertEquals(false, data.isThere())
      assertFailsWith<IOException> { data.text() }

      assertEquals(emptyList(), home.list()?.toList())
    }

  @Test
  fun `when a link leads to a file that is gone then it is there and does not read`() =
    runTest {
      file.parentFile.mkdirs()
      val link = runCatchingLink()
      assumeTrue("Symbolic links cannot be created here", link)

      assertEquals(true, data.isThere())
      assertFailsWith<IOException> { data.text() }
    }

  @Test
  fun `when its folder does not open then nobody can tell`() =
    runTest {
      write("{}".encodeToByteArray())
      val folder = file.parentFile.toPath()
      assumeTrue("POSIX permissions are unsupported here", "posix" in folder.fileSystem.supportedFileAttributeViews())
      Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("---------"))
      try {
        assumeTrue("This user may open everything", !Files.isReadable(folder))

        assertNull(data.isThere())
        assertFailsWith<IOException> { data.text() }
      } finally {
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwx------"))
      }
    }

  @Test
  fun `when the app runs from sources then it finds the file of its own environment and not that of the installed app`() =
    runTest {
      write("installed".encodeToByteArray())
      System.setProperty("vibits.env", "own")
      assertEquals(false, data.isThere())

      File(home, "Documents/Vibits-own").mkdirs()
      File(home, "Documents/Vibits-own/memos.json").writeText("own")

      assertEquals("own", data.text())
    }

  private fun write(bytes: ByteArray) {
    file.parentFile.mkdirs()
    file.writeBytes(bytes)
  }

  private fun runCatchingLink(): Boolean =
    try {
      Files.createSymbolicLink(file.toPath(), File(home, "gone.json").toPath())
      true
    } catch (_: IOException) {
      false
    }
}
