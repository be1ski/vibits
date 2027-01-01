package space.be1ski.vibits.server.elapsed

import kotlinx.serialization.json.Json
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.ElapsedHabitFields
import space.be1ski.vibits.contract.encodeAnswer
import space.be1ski.vibits.server.Plan
import space.be1ski.vibits.server.Write
import space.be1ski.vibits.server.assertRefused
import space.be1ski.vibits.server.record
import kotlin.test.Test
import kotlin.test.assertEquals

class PutElapsedHabitTest {
  private val habits = habits(HAIRCUT, PLANTS)
  private val november = events("2026-11", "haircut 2026-11-29T12:00:00")
  private val haircut = ElapsedHabitFields("Haircut", "#607D8B", moment("2026-11-01T12:00:00Z"))

  @Test
  fun `when it is the first habit of all then the list is made and Memos sets its time`() {
    assertEquals(
      Plan.Carry(listOf(Write.Create("elapsed-config", "#elapsed/config\n\n$HAIRCUT\n", null))),
      planOf(putHabit(), emptyList()),
    )
  }

  @Test
  fun `when a habit is new then it goes to the end and the others stay as they are`() {
    val command = putHabit("filter", "Changing the filter", "#00AAFF", "2027-01-05T21:00:00+03:00")

    assertEquals(
      Plan.Carry(
        listOf(
          Write.Edit(
            habits,
            "#elapsed/config\n\n$HAIRCUT\n$PLANTS\nChanging the filter | #elapsed/filter | #00AAFF | 2027-01-05T18:00:00\n",
          ),
        ),
      ),
      planOf(command, listOf(habits, november)),
    )
  }

  @Test
  fun `when the seen habit still stands there then it is changed in its place`() {
    listOf(
      putHabit(label = "Hair", base = haircut) to "Hair | #elapsed/haircut | #607D8B | 2026-11-01T12:00:00",
      putHabit(color = "#FFFFFF", base = haircut) to "Haircut | #elapsed/haircut | #FFFFFF | 2026-11-01T12:00:00",
      putHabit(startedAt = "2026-11-29T12:00:00Z", base = haircut) to "Haircut | #elapsed/haircut | #607D8B | 2026-11-29T12:00:00",
      putHabit(label = "Hair", base = haircut.copy(startedAt = moment("2026-11-01T15:00:00+03:00"))) to
        "Hair | #elapsed/haircut | #607D8B | 2026-11-01T12:00:00",
    ).forEach { (command, line) ->
      assertEquals(
        Plan.Carry(listOf(Write.Edit(habits, "#elapsed/config\n\n$line\n$PLANTS\n"))),
        planOf(command, listOf(habits, november)),
        line,
      )
    }
  }

  @Test
  fun `when what is wanted already stands there then nothing is written whatever the base`() {
    listOf(
      putHabit(),
      putHabit(startedAt = "2026-11-01T13:00:00+01:00"),
      putHabit(base = haircut),
      putHabit(base = haircut.copy(label = "Hair")),
    ).forEach { assertEquals(Plan.Carry(emptyList()), planOf(it, listOf(habits))) }
  }

  @Test
  fun `when something else than the base stands there then it is a conflict with what stands there`() {
    val now = """{"label":"Haircut","color":"#607D8B","startedAt":"2026-11-01T12:00:00Z"}"""
    mapOf(
      putHabit(label = "Hair") to now,
      putHabit(label = "Hair", base = haircut.copy(label = "Cut")) to now,
      putHabit(label = "Hair", base = haircut.copy(color = "#FFFFFF")) to now,
      putHabit(label = "Hair", base = haircut.copy(startedAt = moment("2026-11-02T12:00:00Z"))) to now,
      putHabit("filter", base = haircut) to "null",
    ).forEach { (command, expected) ->
      assertEquals(Json.parseToJsonElement(expected), assertRefused<ApiError.Conflict>(planOf(command, listOf(habits))).now)
    }
  }

  @Test
  fun `when a field cannot stand in the record then the command is refused before the records are looked at`() {
    val damaged = listOf(habits("Plants"))
    listOf("", " ", " Hair", "Hair ", "Hair\ncut", "Hair\u2028cut", "Hair | cut", "Hair#cut").forEach { label ->
      assertRefused<ApiError.Invalid>(planOf(putHabit(label = label), damaged), label)
    }
    listOf("", "#607d8b", "607D8B").forEach { color ->
      assertRefused<ApiError.Invalid>(planOf(putHabit(color = color), damaged), color)
    }
    assertRefused<ApiError.ReservedText>(planOf(putHabit(label = "See #Elapsed/haircut"), damaged))
  }

  @Test
  fun `when a new id cannot stand in a tag or is reserved then the command is refused`() {
    listOf("", "hair cut", "hair#cut", "hair|cut", "hair\u0085cut", "log", "logbook", "config_2").forEach { id ->
      assertRefused<ApiError.Invalid>(planOf(putHabit(id), listOf(habits)), id)
    }
  }

  @Test
  fun `when the start is after the first event then the error has both moments as they are`() {
    val later = putHabit(startedAt = "2026-11-29T12:00:01Z", base = haircut)
    val changed =
      assertRefused<ApiError.BeforeStart>(planOf(later, listOf(habits, events("2026-12", "haircut 2026-12-20T12:00:00"), november)))
    assertEquals(moment("2026-11-01T12:00:00Z"), changed.startedAt)
    assertEquals(moment("2026-11-29T12:00:00Z"), changed.firstEvent)

    val leftOver = events("2026-10", "filter 2026-10-20T12:00:00")
    val new = assertRefused<ApiError.BeforeStart>(planOf(putHabit("filter"), listOf(habits, leftOver)))
    assertEquals(null, new.startedAt)
    assertEquals(moment("2026-10-20T12:00:00Z"), new.firstEvent)
  }

  @Test
  fun `when a new start lies in the future then it is refused and one that already stands there is not`() {
    val ahead = habits("Haircut | #elapsed/haircut | #607D8B | 2027-01-06T12:00:00")
    val seen = haircut.copy(startedAt = moment("2027-01-06T12:00:00Z"))

    assertRefused<ApiError.Clock>(planOf(putHabit("filter", startedAt = "2027-01-05T18:05:01Z"), listOf(habits)))
    assertRefused<ApiError.Clock>(planOf(putHabit(startedAt = "2027-01-06T12:00:01Z", base = seen), listOf(ahead)))
    assertEquals(
      Plan.Carry(listOf(Write.Edit(ahead, "#elapsed/config\n\nHair | #elapsed/haircut | #607D8B | 2027-01-06T12:00:00\n"))),
      planOf(putHabit(label = "Hair", startedAt = "2027-01-06T12:00:00Z", base = seen), listOf(ahead)),
    )
  }

  @Test
  fun `when the command is done then the answer has the habit as the records hold it in their zone`() {
    val list = record("habits", "#other/config\n\nHaircut | #other/haircut | #607D8B | 2026-11-01T15:00:00\n", now)
    val answer = elapsedSteps(putHabit(label = "Hair"), threeHoursAhead, now).answer(listOf(list), true)

    assertEquals(
      """{"changed":true,"habit":{"id":"haircut","label":"Haircut","color":"#607D8B","startedAt":"2026-11-01T15:00:00+03:00"}}""",
      Json.encodeAnswer(answer),
    )
  }
}
