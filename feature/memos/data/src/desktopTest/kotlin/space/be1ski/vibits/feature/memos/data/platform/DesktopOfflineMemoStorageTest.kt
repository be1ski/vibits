package space.be1ski.vibits.feature.memos.data.platform

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.junit.Assume.assumeNotNull
import org.junit.Assume.assumeTrue
import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import space.be1ski.vibits.feature.memos.data.MemoStorageManagerImpl
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemoDto
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosFileDto
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosRepository
import space.be1ski.vibits.feature.memos.domain.model.Memo
import java.io.File
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DesktopOfflineMemoStorageTest {
  // The texts of 1.8.1 byte for byte: it leaves out what equals a default, in an empty list the key itself.
  private val emptyListOf181 = "{}"
  private val listOf181 =
    """
    {
        "memos": [
            {
                "name": "memos/1",
                "content": "Morning run",
                "createTime": "2026-12-01T08:00:00Z",
                "updateTime": "2026-12-02T09:30:00Z"
            },
            {
                "name": "memos/2",
                "content": "No times"
            },
            {
                "name": "memos/3",
                "createTime": "2026-12-03T10:00:00Z",
                "updateTime": "2026-12-03T10:00:00Z"
            }
        ]
    }
    """.trimIndent()
  private val memosOf181 =
    OfflineMemosFileDto(
      memos =
        listOf(
          OfflineMemoDto("memos/1", "Morning run", createTime = "2026-12-01T08:00:00Z", updateTime = "2026-12-02T09:30:00Z"),
          OfflineMemoDto("memos/2", "No times", createTime = null, updateTime = null),
          OfflineMemoDto("memos/3", "", createTime = "2026-12-03T10:00:00Z", updateTime = "2026-12-03T10:00:00Z"),
        ),
    )
  private val emptyListWithKey =
    """
    {
        "memos": []
    }
    """.trimIndent()
  private val truncated = listOf181.substringBefore("No times")
  private val otherShape = """{"version":2,"items":[{"text":"two years of notes"}]}"""

  @Test
  fun `when the memos file cannot be replaced then save throws and leaves no temporary file`() =
    withTemporaryHome { home ->
      val storageDir = File(home, "Documents/Vibits")
      File(storageDir, "memos.json").mkdirs()

      assertFailsWith<IOException> {
        createOfflineMemoStorage().save(OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "Hello"))))
      }

      assertEquals(listOf("memos.json"), storageDir.list()?.toList())
    }

  @Test
  fun `when two saves succeed then a new storage loads the second content`() =
    withTemporaryHome {
      val second = OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/2", content = "Short")))
      val storage = createOfflineMemoStorage()
      storage.save(OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "A much longer first memo"))))
      storage.save(second)

      assertEquals(second, createOfflineMemoStorage().load())
    }

  @Test
  fun `when saving over stored memos then memos json is replaced by a new file`() =
    withTemporaryHome { home ->
      val memosPath = File(home, "Documents/Vibits/memos.json").toPath()
      Files.createDirectories(memosPath.parent)
      Files.writeString(memosPath, """{"memos":[{"name":"memos/1","content":"Old"}]}""")
      val fileKeyBefore = fileKey(memosPath)
      assumeNotNull(fileKeyBefore)

      createOfflineMemoStorage().save(OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "New"))))

      assertNotEquals(fileKeyBefore, fileKey(memosPath))
    }

  @Test
  fun `when saving over memos json readable only by its owner then it stays readable only by its owner`() =
    withTemporaryHome { home ->
      val memosPath = File(home, "Documents/Vibits/memos.json").toPath()
      Files.createDirectories(memosPath.parent)
      Files.writeString(memosPath, """{"memos":[{"name":"memos/1","content":"Old"}]}""")
      assumeTrue("POSIX permissions are unsupported here", "posix" in memosPath.fileSystem.supportedFileAttributeViews())
      val ownerOnly = PosixFilePermissions.fromString("rw-------")
      Files.setPosixFilePermissions(memosPath, ownerOnly)

      createOfflineMemoStorage().save(OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "New"))))

      assertEquals(ownerOnly, Files.getPosixFilePermissions(memosPath))
    }

  @Test
  fun `when saving over a read only memos json then it is replaced and stays read only`() =
    withTemporaryHome { home ->
      val memosPath = File(home, "Documents/Vibits/memos.json").toPath()
      Files.createDirectories(memosPath.parent)
      Files.writeString(memosPath, """{"memos":[{"name":"memos/1","content":"Old"}]}""")
      assumeTrue("POSIX permissions are unsupported here", "posix" in memosPath.fileSystem.supportedFileAttributeViews())
      val readOnly = PosixFilePermissions.fromString("r--------")
      Files.setPosixFilePermissions(memosPath, readOnly)
      val saved = OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "New")))

      createOfflineMemoStorage().save(saved)

      assertEquals(readOnly, Files.getPosixFilePermissions(memosPath))
      assertEquals(saved, createOfflineMemoStorage().load())
    }

  @Test
  fun `when memos json is a symbolic link then save writes the target and keeps the link`() =
    withTemporaryHome { home ->
      val targetDir = createTempDirectory("vibits-link-target").toFile()
      try {
        val target = File(targetDir, "synced.json")
        target.writeText("""{"memos":[{"name":"memos/1","content":"Old"}]}""")
        val memosPath = File(home, "Documents/Vibits/memos.json").toPath()
        Files.createDirectories(memosPath.parent)
        createSymbolicLinkOrSkip(memosPath, target.toPath())
        val saved = OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "New")))

        createOfflineMemoStorage().save(saved)

        assertTrue(Files.isSymbolicLink(memosPath))
        assertEquals(saved, Json.decodeFromString<OfflineMemosFileDto>(target.readText()))
        assertEquals(listOf("synced.json"), targetDir.list()?.toList())
        assertEquals(
          listOf("memos.json"),
          memosPath.parent
            .toFile()
            .list()
            ?.toList(),
        )
      } finally {
        targetDir.deleteRecursively()
      }
    }

  @Test
  fun `when memos json is a dangling symbolic link then save throws and keeps the link`() =
    withTemporaryHome { home ->
      val memosPath = File(home, "Documents/Vibits/memos.json").toPath()
      Files.createDirectories(memosPath.parent)
      createSymbolicLinkOrSkip(memosPath, File(home, "missing.json").toPath())

      assertFailsWith<IOException> {
        createOfflineMemoStorage().save(OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "New"))))
      }

      assertTrue(Files.isSymbolicLink(memosPath))
      assertEquals(
        listOf("memos.json"),
        memosPath.parent
          .toFile()
          .list()
          ?.toList(),
      )
    }

  @Test
  fun `when memos json is a dangling symbolic link then load throws`() =
    withTemporaryHome { home ->
      val memosPath = File(home, "Documents/Vibits/memos.json").toPath()
      Files.createDirectories(memosPath.parent)
      createSymbolicLinkOrSkip(memosPath, File(home, "missing.json").toPath())

      assertFailsWith<IOException> { createOfflineMemoStorage().load() }
    }

  @Test
  fun `when the stored memos file is corrupt then the load error does not contain the memo text`() =
    withTemporaryHome { home ->
      File(home, "Documents/Vibits").mkdirs()
      File(home, "Documents/Vibits/memos.json").writeText("""{"memos":[{"name":"memos/1","content":"Private diary entry"},]}""")

      val error = assertFailsWith<SerializationException> { createOfflineMemoStorage().load() }

      assertFalse(error.message.orEmpty().contains("Private diary entry"), error.message)
    }

  @Test
  fun `when the stored memos file is not valid JSON then load throws`() =
    withTemporaryHome { home ->
      File(home, "Documents/Vibits").mkdirs()
      File(home, "Documents/Vibits/memos.json").writeText("{ not json")

      assertFailsWith<SerializationException> { createOfflineMemoStorage().load() }
    }

  @Test
  fun `when the memos key holds an invalid UTF-8 byte then load throws`() =
    withTemporaryHome { home ->
      File(home, "Documents/Vibits").mkdirs()
      File(home, "Documents/Vibits/memos.json").writeBytes(
        withInvalidUtf8Byte("""{"me""", """mos":[{"name":"memos/1","content":"Old"}]}"""),
      )

      assertFailsWith<CharacterCodingException> { createOfflineMemoStorage().load() }
    }

  @Test
  fun `when a memo text holds an invalid UTF-8 byte then load throws`() =
    withTemporaryHome { home ->
      File(home, "Documents/Vibits").mkdirs()
      File(home, "Documents/Vibits/memos.json").writeBytes(
        withInvalidUtf8Byte("""{"memos":[{"name":"memos/1","content":"Ol""", """d"}]}"""),
      )

      assertFailsWith<CharacterCodingException> { createOfflineMemoStorage().load() }
    }

  @Test
  fun `when the stored memos hold Cyrillic text then load returns it`() =
    withTemporaryHome { home ->
      File(home, "Documents/Vibits").mkdirs()
      File(home, "Documents/Vibits/memos.json").writeText("""{"memos":[{"name":"memos/1","content":"Привет, мир"}]}""")

      assertEquals(
        OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "Привет, мир"))),
        createOfflineMemoStorage().load(),
      )
    }

  @Test
  fun `when no memos file exists then load returns no memos`() =
    withTemporaryHome {
      assertEquals(OfflineMemosFileDto(memos = emptyList()), createOfflineMemoStorage().load())
    }

  @Test
  fun `when memos json is an empty list, with the key or as 1_8_1 wrote it, then load returns no memos and a memo can be created`() =
    listOf(emptyListOf181, emptyListWithKey).forEach { stored ->
      withTemporaryHome { home ->
        writeMemosJson(home, stored)

        assertEquals(OfflineMemosFileDto(memos = emptyList()), createOfflineMemoStorage().load(), stored)

        runTest { OfflineMemosRepository(createOfflineMemoStorage()).createMemo("Hello") }
        assertEquals(listOf("Hello"), createOfflineMemoStorage().load().memos.map { it.content }, stored)
      }
    }

  @Test
  fun `when memos json is a list of 1_8_1 then load returns its memos and saving them writes the same text`() =
    withTemporaryHome { home ->
      val file = writeMemosJson(home, listOf181)

      val loaded = createOfflineMemoStorage().load()
      createOfflineMemoStorage().save(loaded)

      assertEquals(memosOf181, loaded)
      assertEquals(listOf181, file.readText())
    }

  @Test
  fun `when an empty list is saved then memos json holds the key memos`() =
    withTemporaryHome { home ->
      createOfflineMemoStorage().save(OfflineMemosFileDto(memos = emptyList()))

      assertEquals(emptyListWithKey, File(home, "Documents/Vibits/memos.json").readText())
    }

  @Test
  fun `when memos json is an object of another shape then the load error does not contain its text`() =
    withTemporaryHome { home ->
      writeMemosJson(home, otherShape)

      val error = assertFailsWith<SerializationException> { createOfflineMemoStorage().load() }

      assertFalse(error.stackTraceToString().contains("two years of notes"), error.message)
    }

  @Test
  fun `when memos json is truncated then no write of the repository succeeds or changes it`() = assertWritesFailAndKeep(truncated)

  @Test
  fun `when memos json is an object of another shape then no write of the repository succeeds or changes it`() =
    assertWritesFailAndKeep(otherShape)

  @Test
  fun `when memos json cannot be read then clearAll replaces it with an empty list`() =
    listOf(truncated, otherShape).forEach { stored ->
      withTemporaryHome { home ->
        val file = writeMemosJson(home, stored)

        MemoStorageManagerImpl(createOfflineMemoStorage()).clearAll()

        assertEquals(emptyListWithKey, file.readText(), stored)
      }
    }

  @Test
  fun `when a run in dev saves then it uses its own file and leaves the file of the release`() =
    withTemporaryHome { home ->
      val release = writeMemosJson(home, listOf181)
      val saved = OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "A trial")))

      withEnvironment("dev") {
        assertEquals(OfflineMemosFileDto(memos = emptyList()), createOfflineMemoStorage().load())
        createOfflineMemoStorage().save(saved)
        assertEquals(saved, createOfflineMemoStorage().load())
      }

      assertEquals(listOf181, release.readText())
      assertEquals(saved, Json.decodeFromString<OfflineMemosFileDto>(File(home, "Documents/Vibits-dev/memos.json").readText()))
    }

  @Test
  fun `when memos are saved then the path of the environment leads to the file that holds them`() =
    listOf("prod", "dev").forEach { environment ->
      withTemporaryHome {
        withEnvironment(environment) {
          createOfflineMemoStorage().save(memosOf181)

          assertEquals(listOf181, File(DesktopStoragePaths.offlineMemosPath()).readText(), environment)
        }
      }
    }

  private fun assertWritesFailAndKeep(stored: String) =
    withTemporaryHome { home ->
      val file = writeMemosJson(home, stored)
      val before = file.readBytes()
      val repository = OfflineMemosRepository(createOfflineMemoStorage())

      runTest {
        assertFailsWith<SerializationException>("read") { repository.listMemos() }
        assertFailsWith<SerializationException>("create") { repository.createMemo("New") }
        assertFailsWith<SerializationException>("update") { repository.updateMemo(Memo("memos/1"), "New") }
        assertFailsWith<SerializationException>("delete") { repository.deleteMemo(Memo("memos/1")) }
      }

      assertContentEquals(before, file.readBytes())
      assertEquals(listOf("memos.json"), file.parentFile.list()?.toList())
    }
}

private fun writeMemosJson(
  home: File,
  content: String,
): File =
  File(home, "Documents/Vibits/memos.json").apply {
    parentFile.mkdirs()
    writeText(content)
  }

private fun withEnvironment(
  environment: String,
  block: () -> Unit,
) {
  val original = System.getProperty("vibits.env")
  System.setProperty("vibits.env", environment)
  try {
    block()
  } finally {
    if (original == null) System.clearProperty("vibits.env") else System.setProperty("vibits.env", original)
  }
}

private fun createSymbolicLinkOrSkip(
  link: Path,
  target: Path,
) {
  val created = runCatching { Files.createSymbolicLink(link, target) }
  assumeTrue("Symbolic links cannot be created here: ${created.exceptionOrNull()}", created.isSuccess)
}

private fun withInvalidUtf8Byte(
  before: String,
  after: String,
): ByteArray = before.toByteArray() + 0xFF.toByte() + after.toByteArray()

private fun fileKey(path: Path): Any? = Files.readAttributes(path, BasicFileAttributes::class.java).fileKey()

private fun withTemporaryHome(block: (File) -> Unit) {
  val originalHome = System.getProperty("user.home")
  val home = createTempDirectory("vibits-offline-storage").toFile()
  val originalEnvironment = System.clearProperty("vibits.env")
  System.setProperty("user.home", home.path)
  try {
    block(home)
  } finally {
    System.setProperty("user.home", originalHome)
    if (originalEnvironment != null) System.setProperty("vibits.env", originalEnvironment)
    home.deleteRecursively()
  }
}
