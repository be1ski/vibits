package space.be1ski.vibits.server.elapsed

import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.DeleteEvent
import space.be1ski.vibits.contract.EventFields
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.server.Read
import space.be1ski.vibits.server.Refusal
import space.be1ski.vibits.server.elapsedSettings
import space.be1ski.vibits.server.stepsOf
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Instant

class ElapsedTest {
  @Test
  fun `when elapsed habits are asked for then they are refused as a defect`() {
    val now = Instant.parse("2027-01-05T18:00:00Z")
    val deletion = DeleteEvent("58b2e7a4-0c9d-4f16-a3e8-d4c7f9b05177", "haircut", Moment(now), EventFields(null))

    listOf(
      { stepsOf(deletion, elapsedSettings, now) },
      { stepsOf(Read.Elapsed(null, null), elapsedSettings, now) },
    ).forEach { steps -> assertIs<ApiError.Defect>(assertFailsWith<Refusal> { steps() }.error) }
  }
}
