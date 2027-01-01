package space.be1ski.vibits.server

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.contract.ApiError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val META = "/api/v1/meta"
private const val DAILY = "/api/v1/habits/daily"
private const val SUMMARY = "/api/v1/habits/daily/summary"
private const val ELAPSED = "/api/v1/habits/elapsed"
private const val THOUGHTS = "/api/v1/thoughts"

class ParametersTest {
  private val berlin = TimeZoneContext.System.get("Europe/Berlin")

  @Test
  fun `when a path takes no parameters then it is read without any`() {
    assertEquals(Read.Meta, readOf(META, ""))
    assertEquals(Read.Daily, readOf(DAILY, ""))
    assertEquals(Read.Thoughts, readOf(THOUGHTS, ""))
  }

  @Test
  fun `when the path is not one of ours then there is no read`() {
    listOf(
      "",
      "/",
      "/api/v1",
      "/api/v1/",
      "$META/",
      "/$META",
      "/api/v1/Meta",
      "/api/v2/meta",
      "/api/v1/met%61",
      "/api/v1/%zz",
      "/api/v1/habits",
      "$THOUGHTS/41f7c2a8",
      "$THOUGHTS#a",
      COMMANDS_PATH,
    ).forEach { assertNull(readOf(it, "from=%zz"), it) }
  }

  @Test
  fun `when a path is one of ours then the log may name it`() {
    listOf(META, DAILY, SUMMARY, ELAPSED, THOUGHTS, "/api/v1/commands").forEach { assertTrue(isKnownPath(it), it) }
    listOf("", "/", "$META/", "/api/v1/river").forEach { assertFalse(isKnownPath(it), it) }
  }

  @Test
  fun `when a summary has its three parameters in any order then they are read`() {
    val expected = Read.Summary(LocalDate(2027, 1, 4), LocalDate(2027, 1, 9), berlin)

    assertEquals(expected, readOf(SUMMARY, "from=2027-01-04&to=2027-01-09&zone=Europe/Berlin"))
    assertEquals(expected, readOf(SUMMARY, "zone=Europe%2FBerlin&to=2027-01-09&from=2027%2D01%2D04"))
  }

  @Test
  fun `when elapsed habits are asked for then each side of the period may be open`() {
    val from = LocalDate(2027, 1, 1)
    val to = LocalDate(2027, 1, 31)

    assertEquals(Read.Elapsed(from, to), readOf(ELAPSED, "from=2027-01-01&to=2027-01-31"))
    assertEquals(Read.Elapsed(from, null), readOf(ELAPSED, "from=2027-01-01"))
    assertEquals(Read.Elapsed(null, to), readOf(ELAPSED, "to=2027-01-31"))
    assertEquals(Read.Elapsed(null, null), readOf(ELAPSED, ""))
  }

  @Test
  fun `when a parameter is unknown then it is invalid`() {
    listOf(META, DAILY, THOUGHTS).forEach { path ->
      listOf("mood=good", "from=2027-01-04", "mood", "=", "&", "=good").forEach { assertInvalid(path, it) }
    }
    listOf(
      "mood=good",
      "From=2027-01-01",
      "zone=UTC",
      "&",
      "=good",
      "to=2027-01-31&&from=2027-01-01",
    ).forEach { assertInvalid(ELAPSED, it) }
    assertInvalid(SUMMARY, "from=2027-01-04&to=2027-01-09&zone=UTC&mood=good")
    assertInvalid(SUMMARY, "from=2027-01-04&to=2027-01-09&zone=UTC&")
  }

  @Test
  fun `when a parameter of the summary is missing then it is invalid`() {
    listOf("", "to=2027-01-09&zone=UTC", "from=2027-01-04&zone=UTC", "from=2027-01-04&to=2027-01-09").forEach { assertInvalid(SUMMARY, it) }
  }

  @Test
  fun `when a parameter is repeated then it is invalid even with the same value`() {
    assertInvalid(ELAPSED, "from=2027-01-01&from=2027-01-01")
    assertInvalid(ELAPSED, "from=2027-01-01&fro%6D=2027-01-01")
    assertInvalid(SUMMARY, "from=2027-01-04&to=2027-01-09&zone=UTC&zone=UTC")
  }

  @Test
  fun `when a parameter is empty then it is invalid`() {
    listOf("from=", "from", "to=", "from=&to=2027-01-31").forEach { assertInvalid(ELAPSED, it) }
    assertInvalid(SUMMARY, "from=2027-01-04&to=2027-01-09&zone=")
    assertInvalid(SUMMARY, "from=2027-01-04&to=2027-01-09&zone")
  }

  @Test
  fun `when a date is not written as in the contract then it is invalid`() {
    listOf("2027-1-4", "2027-02-29", "20270104", "2027-01-04T00:00:00Z", "+2027-01-04", "2027-01-04+", "%202027-01-04", "today").forEach {
      assertInvalid(ELAPSED, "from=$it")
      assertInvalid(ELAPSED, "to=$it")
      assertInvalid(SUMMARY, "from=$it&to=2027-01-09&zone=UTC")
    }
  }

  @Test
  fun `when the period begins after its end then it is invalid`() {
    assertInvalid(ELAPSED, "from=2027-01-02&to=2027-01-01")
    assertInvalid(SUMMARY, "from=2027-01-02&to=2027-01-01&zone=UTC")
    assertEquals(Read.Elapsed(LocalDate(2027, 1, 1), LocalDate(2027, 1, 1)), readOf(ELAPSED, "from=2027-01-01&to=2027-01-01"))
  }

  @Test
  fun `when a summary has 3660 days then it passes and with one more it is invalid`() {
    assertIs<Read.Summary>(readOf(SUMMARY, "from=2017-01-01&to=2027-01-08&zone=UTC"))
    assertInvalid(SUMMARY, "from=2017-01-01&to=2027-01-09&zone=UTC")
    assertInvalid(SUMMARY, "from=0000-01-01&to=9999-12-31&zone=UTC")
  }

  @Test
  fun `when elapsed habits are asked for over more days then they pass`() {
    assertIs<Read.Elapsed>(readOf(ELAPSED, "from=2017-01-01&to=2027-01-09"))
    assertIs<Read.Elapsed>(readOf(ELAPSED, "from=0000-01-01&to=9999-12-31"))
  }

  @Test
  fun `when the zone has no name in the database then it is invalid`() {
    listOf("%2B03:00", "+03:00", "Nowhere/City", "europe/berlin", "Z", "UTC%2B3", "..%2F..%2Fetc").forEach {
      assertInvalid(SUMMARY, "from=2027-01-04&to=2027-01-09&zone=$it")
    }
  }

  @Test
  fun `when a percent sign has nonsense behind it then it is invalid`() {
    listOf("%", "%z", "%zz", "%2", "2027-01-04%", "%FF", "%ED%A0%80").forEach {
      assertInvalid(ELAPSED, "from=$it")
      assertInvalid(ELAPSED, "$it=2027-01-04")
      assertInvalid(META, it)
      assertInvalid(SUMMARY, "from=2027-01-04&to=2027-01-09&zone=$it")
    }
  }

  private fun assertInvalid(
    path: String,
    query: String,
  ) {
    assertIs<ApiError.Invalid>(assertFailsWith<Refusal>("$path?$query") { readOf(path, query) }.error, "$path?$query")
  }
}
