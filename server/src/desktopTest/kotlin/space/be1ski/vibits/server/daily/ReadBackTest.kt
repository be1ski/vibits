package space.be1ski.vibits.server.daily

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.DailyCommand
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitListAnswer
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.isNewDailyHabitId
import space.be1ski.vibits.server.Plan
import space.be1ski.vibits.server.Record
import space.be1ski.vibits.server.Write
import space.be1ski.vibits.server.isOneLine
import space.be1ski.vibits.server.record
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

private const val ROUNDS = 2_000
private const val COMMAND = "7c1e0b52-90b4-4f7a-9a3e-6f20d5b8c411"
private const val LIST = "c5a0f6d2-3b1e-4e57-b0f4-2a9d7c6e1835"
private val NOW = Instant.parse("2027-01-05T18:00:00Z")

/** Pieces that mean something in the records, and characters that some function takes for a space or a line end. */
private val PIECES =
  listOf("#habits/", "#habit/", "#daily", "#", "|", " | ", "- [ ] ", "[x]", "_", "/", "-", " ", "\t", "\u001C", "\u0085", "\u00A0") +
    listOf("\u180E", "\u200B", "\u200D", "\u2028", "\u3000", "\uFEFF", "\u0301", "\uD83D\uDEB0", "a", "Z", "7", "ж", "水")

class ReadBackTest {
  private val seed = Random.nextInt()
  private val random = Random(seed)

  private fun text(passes: (String) -> Boolean): String =
    generateSequence { (1..random.nextInt(1, 9)).joinToString("") { piece() } }.first(passes)

  private fun piece(): String =
    if (random.nextInt(4) > 0) {
      PIECES.random(random)
    } else {
      generateSequence { random.nextInt(0x20, 0x20000) }.first { it !in 0xD800..0xDFFF }.let(Character::toString)
    }

  private fun habits(): List<Habit> =
    (1..random.nextInt(1, 6))
      .map { Habit(text(::isNewDailyHabitId), text(::isOneLine), "#%06X".format(random.nextInt(0x1000000))) }
      .distinctBy { it.id }

  /** The records once [command] is carried out on [records]. */
  private fun created(
    command: DailyCommand,
    records: List<Record>,
  ): Record {
    val plan = assertIs<Plan.Carry>(dailySteps(command, "elapsed", NOW).plan(records), "seed $seed, $command")
    val write = assertIs<Write.Create>(plan.writes.single())
    return record(write.id, write.content, write.createTime ?: NOW)
  }

  @Test
  fun `when ids and labels pass their checks then lists and days of them read back`() {
    println("seed $seed")
    repeat(ROUNDS) {
      val habits = habits()
      val put = PutHabitList(COMMAND, LIST, Moment(NOW), habits, null)
      val list = created(put, emptyList())
      val answer = dailySteps(put, "elapsed", NOW).answer(listOf(list), true)
      assertEquals(habits, assertIs<HabitListAnswer>(answer).list.habits, "seed $seed")

      val marks = habits.shuffled(random).map { Mark(it.id, done = true) }
      val day = created(SetMarks(COMMAND, LocalDate(2027, 1, 5), marks), listOf(list))
      assertEquals(marks, listOf(list, day).days().single().marks, "seed $seed")
    }
  }
}
