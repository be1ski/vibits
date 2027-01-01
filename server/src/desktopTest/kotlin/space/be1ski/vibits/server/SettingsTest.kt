package space.be1ski.vibits.server

import java.io.File
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectory
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val PHONE = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
private const val BOT = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"

class SettingsTest {
  private val folder = createTempDirectory("settings")
  private val oldTexts = folder.resolve("old-texts").createDirectory()
  private val tokenFile = folder.resolve("memos-token").apply { writeText("memos_pat_river\n") }

  private val good =
    """
    {"port": 8080, "oldTexts": "$oldTexts",
     "memos": {"url": "http://memos:5230", "tokenFile": "$tokenFile"},
     "webOrigins": ["https://vibits.example.org"],
     "elapsed": {"prefix": "elapsed", "zone": "UTC"},
     "keys": {"phone": "$PHONE", "bot": "$BOT"}}
    """.trimIndent()

  @OptIn(ExperimentalPathApi::class)
  @AfterTest
  fun cleanUp() {
    unlock()
    folder.deleteRecursively()
  }

  @Test
  fun `when every field is right then the settings have all of them`() {
    val settings = read(good)

    assertEquals(8080, settings.port)
    assertEquals(oldTexts, settings.oldTexts)
    assertEquals("http://memos:5230", settings.memosUrl)
    assertEquals("memos_pat_river", settings.memosToken)
    assertEquals(listOf("https://vibits.example.org"), settings.clients.webOrigins)
    assertEquals("elapsed", settings.elapsed.prefix)
    assertEquals("UTC", settings.elapsed.zone.id)
    assertEquals(mapOf(PHONE to "phone", BOT to "bot"), settings.clients.keys)
  }

  @Test
  fun `when the file is missing or is no JSON then a message says so without quoting it`() {
    assertEquals(
      "The file of the settings cannot be read",
      assertFailsWith<SettingsProblem> { readSettings(folder.resolve("nothing.json")) }.message,
    )
    listOf("", "{\"port\": secret-value", "$good secret-value").forEach { text ->
      assertEquals("The file of the settings is not JSON", assertFailsWith<SettingsProblem>(text) { read(text) }.message)
    }
    listOf("secret-value", "\"secret-value\"", "[\"secret-value\"]").forEach { assertRefused("The file of the settings", it) }
  }

  @Test
  fun `when a field is unknown then the message names it with its place`() {
    assertRefused("Unknown field mood", good.replace("\"port\"", "\"mood\": \"secret-value\", \"port\""))
    assertRefused("Unknown field memos.mood", good.replace("\"url\"", "\"mood\": \"secret-value\", \"url\""))
    assertRefused("Unknown field elapsed.mood", good.replace("\"prefix\"", "\"mood\": \"secret-value\", \"prefix\""))
  }

  @Test
  fun `when a field is missing then the message names it with its place`() {
    assertRefused("Missing field port", good.replace("\"port\": 8080, ", ""))
    assertRefused("Missing field oldTexts", good.replace("\"oldTexts\": \"$oldTexts\",", ""))
    assertRefused("Missing field memos", good.replace(Regex("\"memos\": \\{.*},"), ""))
    assertRefused("Missing field memos.url", good.replace("\"url\": \"http://memos:5230\", ", ""))
    assertRefused("Missing field memos.tokenFile", good.replace(", \"tokenFile\": \"$tokenFile\"", ""))
    assertRefused("Missing field webOrigins", good.replace(Regex("\"webOrigins\": \\[.*],"), ""))
    assertRefused("Missing field elapsed", good.replace(Regex("\"elapsed\": \\{.*},"), ""))
    assertRefused("Missing field elapsed.prefix", good.replace("\"prefix\": \"elapsed\", ", ""))
    assertRefused("Missing field elapsed.zone", good.replace(", \"zone\": \"UTC\"", ""))
    assertRefused("Missing field keys", good.replace(Regex(",\\s*\"keys\": \\{.*}}"), "}"))
  }

  @Test
  fun `when a value has the wrong type then the message names its field`() {
    val others = listOf("null", "true", "17", "[17]", "{\"secret-value\": 17}", "[\"secret-value\"]")
    others.forEach { other ->
      assertRefused("oldTexts", good.replace("\"$oldTexts\"", other))
      assertRefused("memos.url", good.replace("\"http://memos:5230\"", other))
      assertRefused("memos.tokenFile", good.replace("\"$tokenFile\"", other))
      assertRefused("webOrigins[0]", good.replace("\"https://vibits.example.org\"", other))
      assertRefused("elapsed.prefix", good.replace("\"elapsed\", \"zone\"", "$other, \"zone\""))
      assertRefused("elapsed.zone", good.replace("\"UTC\"", other))
      assertRefused("keys.phone", good.replace("\"$PHONE\"", other))
    }
    listOf("null", "true", "\"8080\"", "80.5", "99999999999", "[8080]", "{}").forEach { assertRefused("port", good.replace("8080", it)) }
    listOf("null", "17", "\"secret-value\"", "[\"secret-value\"]").forEach { other ->
      assertRefused("memos", good.replace(Regex("\"memos\": \\{.*},"), "\"memos\": $other,"))
      assertRefused("elapsed", good.replace(Regex("\"elapsed\": \\{.*},"), "\"elapsed\": $other,"))
      assertRefused("keys", good.replace(Regex("\"keys\": \\{.*}}"), "\"keys\": $other}"))
    }
    listOf("null", "17", "\"secret-value\"", "{}").forEach { other ->
      assertRefused("webOrigins", good.replace(Regex("\\[.*]"), other))
    }
  }

  @Test
  fun `when the port is from 1 to 65535 then it passes and no other does`() {
    listOf(1, 65535).forEach { assertEquals(it, read(good.replace("8080", "$it")).port) }
    listOf(0, -1, 65536).forEach { assertRefused("port", good.replace("8080", "$it")) }
  }

  @Test
  fun `when the folder for old texts is missing or is no folder or cannot be written to then it is refused`() {
    assertRefused("oldTexts", good.replace("$oldTexts", "$folder/secret-value"))
    assertRefused("oldTexts", good.replace("$oldTexts", "$tokenFile"))
    assertRefused("oldTexts", good.replace("$oldTexts", "secret-value\\u0000"))
    listOf<(File) -> Boolean>({ it.setWritable(false) }, { it.setReadable(false) }, { it.setExecutable(false) }).forEach { lock ->
      assertTrue(lock(oldTexts.toFile()))
      assertProblem("oldTexts", good)
      unlock()
    }
  }

  private fun unlock() {
    oldTexts.toFile().apply {
      setWritable(true)
      setReadable(true)
      setExecutable(true)
    }
  }

  @Test
  fun `when the address of Memos is http or https with a host and maybe a path then it passes`() {
    listOf(
      "https://memos.example.org",
      "http://memos_app:5230",
      "http://192.168.1.5:5230/memos",
      "http://[fd00::5]:5230",
      "https://example.org/a/b",
    ).forEach { assertEquals(it, read(good.replace("http://memos:5230", it)).memosUrl) }
  }

  @Test
  fun `when the address of Memos is anything else then it is refused`() {
    listOf(
      "",
      "secret-value",
      "memos:5230",
      "ftp://secret-value",
      "http://",
      "http:///secret-value",
      "http://:5230",
      "http://secret-value:port",
      "http://secret-value:65536",
      "http://[bad]",
      "http://secret-value:0/memos",
      "http://secret-value/",
      "http://secret-value/memos/",
      "http://secret-value?a=b",
      "http://secret-value/memos?a=b",
      "http://secret-value#a",
      "http://person:secret-value@memos",
      "http://secret-value memos",
      " http://secret-value",
    ).forEach { assertRefused("memos.url", good.replace("http://memos:5230", it)) }
  }

  @Test
  fun `when the file of the token is missing or holds no word of ASCII then it is refused`() {
    assertRefused("memos.tokenFile", good.replace("$tokenFile", "$folder/secret-value"))
    assertRefused("memos.tokenFile", good.replace("$tokenFile", "$folder"))
    listOf("", " \n", "secret-value two", "secret-value\nsecond", "secret-value\u0000", "secret-välue", "\uFEFFsecret-value").forEach {
      tokenFile.writeText(it)
      assertProblem("memos.tokenFile", good)
    }
  }

  @Test
  fun `when an origin is written as a browser sends it then it passes`() {
    listOf(
      "https://vibits.example.org",
      "http://localhost:8081",
      "http://192.168.1.5",
      "http://255.0.0.1:8081",
      "http://1.example.org",
      "http://[fd00::5]:8081",
      "https://vibits.example.org:80",
      "http://vibits.example.org:443",
      "http://vibits.example.org:8080",
      "https://vibits.example.org:8443",
    ).forEach { assertEquals(listOf(it), read(good.replace("https://vibits.example.org", it)).clients.webOrigins) }
    assertEquals(emptyList(), read(good.replace("[\"https://vibits.example.org\"]", "[]")).clients.webOrigins)
  }

  @Test
  fun `when an origin is written as no browser sends it then it is refused`() {
    listOf(
      "",
      "*",
      "null",
      "secret-value.example.org",
      "ftp://secret-value.example.org",
      "https://Secret-Value.example.org",
      "HTTPS://secret-value.example.org",
      "https://secret-value.example.org/",
      "https://secret-value.example.org/app",
      "https://secret-value.example.org?a",
      "https://secret-value.example.org#a",
      "https://secret-value.example.org:443",
      "http://secret-value.example.org:80",
      "http://secret-value.example.org:",
      "http://secret-value.example.org:08081",
      "http://secret-value.example.org:65536",
      "http://127.1:9000",
      "http://300.1.2.3",
      "http://127.0.0.01",
      "http://1.2.3.4.5",
      "http://secret-value.7",
      "http://2130706433",
      "https://[bad]",
      "https://person@secret-value.example.org",
      "https://",
      "https://secret-välue.example.org",
      "https://secret-value.example.org\\n",
    ).forEach {
      assertRefused(
        "webOrigins[1]",
        good.replace("[\"https", "[\"https://b.example.org\", \"https").replace("https://vibits.example.org", it),
      )
    }
  }

  @Test
  fun `when the prefix has 1 to 24 letters and digits and hyphens then it passes`() {
    listOf("e", "7", "Elapsed-2", "a".repeat(24), "habits2").forEach {
      assertEquals(it, read(good.replace("\"elapsed\", \"zone\"", "\"$it\", \"zone\"")).elapsed.prefix)
    }
  }

  @Test
  fun `when the prefix is anything else or that of daily habits then it is refused`() {
    listOf(
      "",
      "-secret",
      "secret_value",
      "secret/value",
      "secret value",
      "sécret",
      "a".repeat(25),
      "habits",
      "HABITS",
      "Habits",
      "e\\n",
    ).forEach {
      assertRefused("elapsed.prefix", good.replace("\"elapsed\", \"zone\"", "\"$it\", \"zone\""))
    }
  }

  @Test
  fun `when the clock of a zone stays as it is then the zone passes`() {
    listOf("Etc/GMT-3", "Asia/Tbilisi").forEach { assertEquals(it, read(good.replace("UTC", it)).elapsed.zone.id) }
  }

  @Test
  fun `when a zone has no name in the database or its clock will change then it is refused`() {
    listOf("", "Secret/Value", "+03:00", "Z", "utc", "Europe/Berlin", "America/New_York").forEach {
      assertRefused("elapsed.zone", good.replace("UTC", it))
    }
  }

  @Test
  fun `when a digest is not 64 hex digits in lower case then the message names its key`() {
    listOf("", "secret-value", PHONE.dropLast(1), PHONE + "0", PHONE.uppercase(), PHONE.dropLast(1) + "g", "$PHONE\\n").forEach {
      assertRefused("keys.phone", good.replace(PHONE, it))
    }
  }

  @Test
  fun `when a digest stands under two names then it is refused`() {
    assertRefused("keys", good.replace(BOT, PHONE))
  }

  @Test
  fun `when the name of a key is no word for the log then it is refused`() {
    listOf("", "-", "secret value", "secret.value", "sécret", "secret\\nvalue").forEach {
      assertRefused("keys", good.replace("\"bot\"", "\"$it\""))
    }
    assertEquals("Old_phone-2", read(good.replace("\"bot\"", "\"Old_phone-2\"")).clients.keys[BOT])
  }

  @Test
  fun `when there is no key then the settings are refused`() {
    assertRefused("keys", good.replace(Regex("\"keys\": \\{.*}}"), "\"keys\": {}}"))
  }

  private fun read(text: String): Settings = readSettings(folder.resolve("config.json").apply { writeText(text) })

  private fun assertRefused(
    start: String,
    text: String,
  ) {
    assertNotEquals(good, text)
    assertProblem(start, text)
  }

  /** [start] ends where a word ends, so that `memos` is not taken for `memos.url`. */
  private fun assertProblem(
    start: String,
    text: String,
  ) {
    val message = assertFailsWith<SettingsProblem>(text) { read(text) }.message.orEmpty()
    assertContains(message, Regex("^${Regex.escape(start)}(?![.\\[\\w])"), text)
    listOf("secret", PHONE, BOT, "$folder", "memos_pat_river").forEach { assertFalse(it in message.lowercase(), message) }
  }
}
