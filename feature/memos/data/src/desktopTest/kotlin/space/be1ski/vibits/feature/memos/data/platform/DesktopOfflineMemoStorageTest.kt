package space.be1ski.vibits.feature.memos.data.platform

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.junit.Assume.assumeNotNull
import org.junit.Assume.assumeTrue
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemoDto
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosFileDto
import java.io.File
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DesktopOfflineMemoStorageTest {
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
  System.setProperty("user.home", home.path)
  try {
    block(home)
  } finally {
    System.setProperty("user.home", originalHome)
    home.deleteRecursively()
  }
}
