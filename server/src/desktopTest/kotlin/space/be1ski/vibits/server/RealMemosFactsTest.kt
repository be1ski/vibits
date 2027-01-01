package space.be1ski.vibits.server

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Base64
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val OPEN = "INSTANCE_ACCESS_MODE_PUBLIC"
private const val CLOSED = "INSTANCE_ACCESS_MODE_PRIVATE"

/**
 * The first and the last character of each range that the server drops from a tag, as far as a range names characters and not a
 * class of them, and a combining mark.
 */
private val DROPPED =
  (
    "AD 34F 61C 115F 1160 17B4 17B5 180B 180F 200B 200F 202A 202E 2060 " +
      "206F 3164 FE00 FE0F FEFF FFA0 FFF0 FFF8 1BCA0 1BCA3 1D173 1D17A E0000 E0FFF"
  ).split(" ").map { it.toInt(16) }
private const val COMBINING_ACUTE = 0x301

private fun charOf(code: Int) = String(Character.toChars(code))

internal class RealMemosFactsTest : MemosFacts() {
  private val memos = RealMemos()

  override suspend fun ask(
    method: HttpMethod,
    path: String,
    body: JsonObject?,
    token: String?,
  ) = memos.ask(method, path, body, token ?: memos.token)

  override suspend fun put(record: StoredRecord) = memos.put(record)

  @BeforeTest
  fun empty() = runBlocking { memos.clear() }

  private suspend fun openTo(mode: String) {
    val setting = buildJsonObject { putJsonObject("accessSetting") { put("accessMode", mode) } }
    assertStatus(200, ask(HttpMethod.Patch, "/api/instance/settings/ACCESS?updateMask=accessSetting", setting))
  }

  private suspend fun rename(
    from: String,
    to: String,
  ) = ask(HttpMethod.Patch, "/api/users/$from?updateMask=username", buildJsonObject { put("username", to) })

  @Test
  fun `when Memos is open to the public then a wrong token still gets a list`() =
    runBlocking {
      put(storedAt("water-1", "Water"))
      try {
        openTo(OPEN)
        val listed = ask(HttpMethod.Get, "/api/memos", token = WRONG_TOKEN)
        assertStatus(200, listed)
        assertEquals(emptyList(), listed.ids)
        assertRefused(401, UNAUTHENTICATED_CODE, ask(HttpMethod.Get, "/api/auth/me", token = WRONG_TOKEN))
      } finally {
        openTo(CLOSED)
      }
    }

  @Test
  fun `when the user is renamed then the time of the account stays`() =
    runBlocking {
      val before = me()
      try {
        assertStatus(200, rename("exchange", "renamed"))
        val after = me()
        assertEquals("users/renamed", after.string("name"))
        assertEquals(before.string("createTime"), after.string("createTime"))
      } finally {
        rename("renamed", "exchange")
      }
      assertEquals("users/exchange", me().string("name"))
    }

  @Test
  fun `when a memo has hidden content then it shows and goes with the memo`() =
    runBlocking {
      put(storedAt("reading-a", "Reading"))
      put(storedAt("reading-b", "Water"))
      assertStatus(200, post("comment-1", memoBody("A comment") { put("parent", "memos/reading-a") }))
      assertStatus(200, link("reading-a", "reading-b"))
      val attached = attach("reading-a")
      assertStatus(200, attached)
      val file = "/api/${attached.memo.string("name")}"
      assertStatus(200, get(file))
      val memo = get("/api/memos/reading-a").memo
      assertEquals(1, memo.getValue("commentCount").jsonPrimitive.int)
      assertEquals(1, memo.objects("attachments").size)
      assertEquals(1, memo.objects("relations").count { it.string("type") == "REFERENCE" })
      assertEquals(1, get("/api/memos/reading-b").memo.objects("relations").size)
      assertEquals("memos/reading-a", get("/api/memos/comment-1").memo.string("parent"))
      assertStatus(200, delete("reading-a"))
      assertNoSuchMemo(get("/api/memos/comment-1"))
      assertStatus(404, get(file))
      assertEquals(emptyList(), get("/api/memos/reading-b").memo.objects("relations"))
    }

  private suspend fun link(
    from: String,
    to: String,
  ) = ask(
    HttpMethod.Patch,
    "/api/memos/$from/relations",
    buildJsonObject {
      putJsonArray("relations") {
        addJsonObject {
          putJsonObject("memo") { put("name", "memos/$from") }
          putJsonObject("relatedMemo") { put("name", "memos/$to") }
          put("type", "REFERENCE")
        }
      }
    },
  )

  private suspend fun attach(id: String) =
    ask(
      HttpMethod.Post,
      "/api/attachments",
      buildJsonObject {
        put("filename", "pages.txt")
        put("type", "text/plain")
        put("content", Base64.getEncoder().encodeToString("Ten pages".encodeToByteArray()))
        put("memo", "memos/$id")
      },
    )

  @Test
  fun `when there are more memos than a page then the token leads to the rest`() =
    runBlocking {
      listOf("water-1", "water-2", "water-3").forEach { put(storedAt(it, "Water")) }
      val first = list(more = "&pageSize=2")
      val token = first.memo.string("nextPageToken")
      assertTrue(token.isNotEmpty())
      val second = list(more = "&pageSize=2&pageToken=${token.encodeURLParameter()}")
      assertEquals("", second.memo.string("nextPageToken"))
      assertEquals(2, first.ids.size)
      assertEquals(listOf("water-1", "water-2", "water-3"), (first.ids + second.ids).sorted())
      assertEquals(1, second.ids.size)
    }

  @Test
  fun `when memos are of one second then they do not come in the order of their ids`() =
    runBlocking {
      val ids = listOf("water-b", "water-a", "water-c")
      ids.forEach { put(storedAt(it, "Water")) }
      val listed = list().ids
      assertEquals(ids.sorted(), listed.sorted())
      assertNotEquals(ids.sorted(), listed)
    }

  @Test
  fun `when a tag stands in code then Memos makes no tag of it`() =
    runBlocking {
      put(storedAt("span", "`#elapsed/haircut`"))
      put(storedAt("block", "```\n#elapsed/haircut\n```"))
      put(storedAt("tagged", "#elapsed/haircut"))
      assertEquals(listOf("tagged"), list(TAGGED).ids)
    }

  @Test
  fun `when Memos drops a character from a tag then the server sees the tag too`() =
    runBlocking {
      val texts =
        DROPPED.associateWith { "#elap${charOf(it)}sed/x" } + (COMBINING_ACUTE to "#${charOf(COMBINING_ACUTE)}elapsed/x")
      texts.forEach { (code, text) -> put(storedAt(idOf(code), text)) }
      val found = list(TAGGED, "&pageSize=1000").ids.toSet()
      val missed = texts.keys.filterNot { idOf(it) in found }
      texts.filterKeys { idOf(it) in found }.forEach { (code, text) -> assertTrue(hasElapsedTag(text, "elapsed"), idOf(code)) }
      assertEquals(emptyList(), missed.map(::idOf), "Memos makes no tag of these")
    }

  private fun idOf(code: Int) = "dropped-${code.toString(16)}"
}
