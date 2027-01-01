package space.be1ski.vibits.feature.journal.data.platform

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.journal.data.DocumentName
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.system.exitProcess
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopDocumentsTest {
  private val home = createTempDirectory("documents-test")
  private val folder = home.resolve("data")
  private val documents = FileDocuments(folder)
  private val files: List<String> get() = folder.listDirectoryEntries().map(Path::name).sorted()

  @OptIn(ExperimentalPathApi::class)
  @AfterTest
  fun tearDown() = home.deleteRecursively()

  @Test
  fun `when the folder is missing then there is no document and the first write makes it`() =
    runTest {
      DocumentName.entries.forEach {
        assertNull(documents.read(it))
        documents.delete(it)
      }
      assertFalse(folder.exists())

      DocumentName.entries.forEach { documents.write(it, "text of $it") }

      assertEquals(listOf("habits.json", "offline.json", "queue.json", "thoughts.json"), files)
      DocumentName.entries.forEach { assertEquals("text of $it", FileDocuments(folder).read(it)) }
    }

  @Test
  fun `when a document is written again then a new instance reads the last text as it was written`() =
    runTest {
      val text = "Снег 🌨 \u0000 \r\n {\"a\": 1}"
      documents.write(DocumentName.QUEUE, "a text that is longer than the one after it, in every alphabet")
      documents.write(DocumentName.QUEUE, text)

      assertEquals(text, FileDocuments(folder).read(DocumentName.QUEUE))
      assertEquals(text, folder.resolve("queue.json").readText())
    }

  @Test
  fun `when a document is deleted then there is none and the others stay`() =
    runTest {
      documents.write(DocumentName.QUEUE, "one")
      documents.write(DocumentName.OFFLINE, "two")

      documents.delete(DocumentName.QUEUE)
      documents.delete(DocumentName.QUEUE)

      assertNull(documents.read(DocumentName.QUEUE))
      assertEquals(listOf("offline.json"), files)
    }

  @Test
  fun `when a file is empty then it is there and reads as an empty text`() =
    runTest {
      folder.createDirectories().resolve("offline.json").writeText("")

      assertEquals("", documents.read(DocumentName.OFFLINE))
    }

  @Test
  fun `when one byte is no UTF-8 then the read fails and the file stays`() =
    runTest {
      val bytes = "{\"text\":\"snow\"}".encodeToByteArray().also { it[10] = 0xFF.toByte() }
      val file = folder.createDirectories().resolve("offline.json").also { it.writeBytes(bytes) }

      assertFailsWith<CharacterCodingException> { documents.read(DocumentName.OFFLINE) }

      assertEquals(bytes.toList(), file.readBytes().toList())
    }

  @Test
  fun `when a document does not open then that is no missing one`() =
    runTest {
      folder.resolve("offline.json").createDirectories()

      assertFailsWith<IOException> { documents.read(DocumentName.OFFLINE) }
    }

  @Test
  fun `when the write fails then the old text stays`() =
    runTest {
      documents.write(DocumentName.QUEUE, "old")
      assertFailsWith<CharacterCodingException> { documents.write(DocumentName.QUEUE, "half a character \uD83C") }
      assertEquals("old", documents.read(DocumentName.QUEUE))

      // The new text finds no place to be written to
      folder.resolve("queue.json.tmp/in the way").createDirectories()
      assertFailsWith<IOException> { documents.write(DocumentName.QUEUE, "new") }
      assertEquals("old", documents.read(DocumentName.QUEUE))

      // Nor can it take the place of a folder
      folder.resolve("offline.json/in the way").createDirectories()
      assertFailsWith<IOException> { documents.write(DocumentName.OFFLINE, "new") }
      documents.delete(DocumentName.THOUGHTS)
      assertEquals(listOf("offline.json", "offline.json.tmp", "queue.json", "queue.json.tmp"), files)
    }

  @Test
  fun `when a crash or a failure has left half a text then it is not read and the next write or deletion removes it`() =
    runTest {
      documents.write(DocumentName.QUEUE, "old")
      val rest = folder.resolve("queue.json.tmp")

      rest.writeText("a longer text that was not finis")
      assertEquals("old", FileDocuments(folder).read(DocumentName.QUEUE))
      FileDocuments(folder).write(DocumentName.QUEUE, "new")
      assertEquals("new", documents.read(DocumentName.QUEUE))
      assertEquals(listOf("queue.json"), files)

      rest.writeText("a longer text that was not finis")
      FileDocuments(folder).delete(DocumentName.QUEUE)
      assertEquals(emptyList(), files)
    }

  @Test
  fun `when the process ends during a write then it ends after the write`() {
    val java = Path.of(System.getProperty("java.home"), "bin", "java")
    val command = listOf("$java", "-cp", System.getProperty("java.class.path"), EndDuringWrite::class.java.name, "$folder")
    val process = ProcessBuilder(command).inheritIO().start()
    try {
      assertTrue(process.waitFor(30, TimeUnit.SECONDS))
    } finally {
      process.destroyForcibly()
    }

    assertEquals(0, process.exitValue())
    assertEquals(listOf("offline.json"), files)
    assertEquals(LONG_TEXT, Files.size(folder.resolve("offline.json")))
  }

  @Test
  fun `when the app asks for its documents then they lie in the folder of its own data`() =
    runTest {
      val properties = listOf("user.home", "vibits.env").associateWith { System.getProperty(it) }
      try {
        System.setProperty("user.home", "$home")
        System.setProperty("vibits.env", "documents-test")
        createDocuments().write(DocumentName.OFFLINE, "text")

        val written = Files.walk(home).use { paths -> paths.filter(Files::isRegularFile).toList() }.single()
        assertEquals(listOf("Vibits-documents-test", "offline.json"), listOf(written.parent.name, written.name))
      } finally {
        properties.forEach { (key, value) -> if (value == null) System.clearProperty(key) else System.setProperty(key, value) }
      }
    }
}

private const val LONG_TEXT = 50_000_000L

/** The main class of a process that ends as soon as it has asked for a write, and in the thread that asked. */
internal object EndDuringWrite {
  @JvmStatic
  fun main(arguments: Array<String>): Unit =
    runBlocking {
      val documents = FileDocuments(Path.of(arguments.single()))
      val text = "x".repeat(LONG_TEXT.toInt())
      // All the threads the disk is written from are taken, so the write has to wait for one
      repeat(maxOf(64, Runtime.getRuntime().availableProcessors())) { launch(Dispatchers.IO) { Thread.sleep(300) } }
      launch(start = CoroutineStart.UNDISPATCHED) { documents.write(DocumentName.OFFLINE, text) }
      exitProcess(0)
    }
}
