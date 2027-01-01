package space.be1ski.vibits.server.daily

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.server.Read
import space.be1ski.vibits.server.Refusal
import space.be1ski.vibits.server.elapsedSettings
import space.be1ski.vibits.server.stepsOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Instant

class DailyTest {
  @Test
  fun `when daily habits are asked for then they are refused as a defect`() {
    val now = Instant.parse("2027-01-05T18:00:00Z")
    val date = LocalDate(2027, 1, 5)

    listOf(
      { stepsOf(SetMarks("0d9f6a3e-52c1-4b0e-8a57-3f1c2b7d9e10", date, emptyList()), elapsedSettings, now) },
      { stepsOf(Read.Daily, elapsedSettings, now) },
      { stepsOf(Read.Summary(date, date, TimeZone.UTC), elapsedSettings, now) },
    ).forEach { steps -> assertIs<ApiError.Defect>(assertFailsWith<Refusal> { steps() }.error) }
  }
}
