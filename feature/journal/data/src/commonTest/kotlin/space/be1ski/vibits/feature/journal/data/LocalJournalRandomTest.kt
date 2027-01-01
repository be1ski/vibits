package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.test.moment
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

private const val JOURNALS = 300
private const val COMMANDS = 40
private val habits = listOf("water", "reading", "walking", "music").map { Habit(it, it, "#4CAF50") }

class LocalJournalRandomTest {
  @Test
  fun `when random commands come then only what they name changes and a new instance reads the same`() =
    runTest {
      val seed = Random.nextLong()
      println("LocalJournalRandomTest: seed $seed")
      val random = Random(seed)
      var kept = 0
      var refused = 0
      repeat(JOURNALS) { number ->
        val documents = FakeDocuments()
        val journal = entered(documents)
        repeat(COMMANDS) {
          val before = journal.view.value.journal
          val text = documents.texts[DocumentName.OFFLINE]
          val command = random.command(before)
          val name = "seed $seed, journal $number, $command"

          if (journal.send(command, "offline")) {
            kept++
            val after = journal.view.value.journal
            assertEquals(before.without(command), after.without(command), name)
            assertNothingTwice(after, name)
            assertEquals(journal.view.value, entered(FakeDocuments(documents.texts)).view.value, name)
          } else {
            refused++
            assertEquals(before, journal.view.value.journal, name)
            assertEquals(text, documents.texts[DocumentName.OFFLINE], name)
          }
        }
      }
      assertTrue(kept > JOURNALS && refused > JOURNALS, "$kept kept, $refused refused, seed $seed")
    }

  private suspend fun entered(documents: Documents) = LocalJournal(documents, OFFLINE_OWNER, asksConflicts = true).also { it.synchronize() }

  /** The journal but for what [command] names; of its day the marks it does not name. */
  private fun Journal.without(command: Command): List<Any> =
    when (command) {
      is SetMarks -> {
        val named = command.marks.map { it.habit }
        val day = days.find { it.date == command.date }
        listOf(lists, days.filter { it.date != command.date }, day?.marks.orEmpty().filter { it.habit !in named }, thoughts)
      }
      is PutHabitList -> listOf(lists.filter { it.id != command.list }, days, thoughts)
      is DeleteHabitList -> listOf(lists.filter { it.id != command.list }, days, thoughts)
      is PutThought -> listOf(lists, days, thoughts.filter { it.id != command.thought })
      is DeleteThought -> listOf(lists, days, thoughts.filter { it.id != command.thought })
      else -> error("The app does not send $command")
    }

  private fun assertNothingTwice(
    journal: Journal,
    name: String,
  ) {
    val ids = listOf(journal.lists.map { it.id }, journal.days.map { it.date }, journal.thoughts.map { it.id })
    val inner = journal.lists.map { list -> list.habits.map { it.id } } + journal.days.map { day -> day.marks.map { it.habit } }
    (ids + inner).forEach { assertEquals(it.distinct(), it, name) }
  }

  /** Mostly made on what stands in [journal], and now and then on something else. */
  private fun Random.command(journal: Journal): Command {
    val list = journal.lists.randomOrNull(this)
    val thought = journal.thoughts.randomOrNull(this)
    val isStale = nextInt(5) == 0
    val newest = journal.lists.lastOrNull()?.habits
    val base = if (isStale) someHabits() else newest
    return when (nextInt(7)) {
      0 -> PutHabitList("c", "list ${nextInt(9)}", someMoment(), someHabits(), base)
      1 -> PutHabitList("c", list?.id ?: "gone", since = null, someHabits(), if (isStale) someHabits() else list?.habits.orEmpty())
      2 -> DeleteHabitList("c", list?.id ?: "gone", if (isStale) someHabits() else list?.habits.orEmpty())
      3 -> PutThought("c", "thought ${nextInt(9)}", "text ${nextInt()}", someMoment(), base = null)
      4 -> PutThought("c", thought?.id ?: "gone", "text ${nextInt()}", someMoment(), if (isStale) "other" else thought?.text)
      5 -> DeleteThought("c", thought?.id ?: "gone", if (isStale) "other" else thought?.text.orEmpty())
      else ->
        SetMarks(
          "c",
          LocalDate(2027, 1, 1).plus(nextInt(6), DateTimeUnit.DAY),
          someHabits(min = 1).map { Mark(it.id, nextBoolean()) },
        )
    }
  }

  private fun Random.someHabits(min: Int = 0): List<Habit> = habits.shuffled(this).take(nextInt(min, habits.size + 1))

  /** Few enough that two things are made in one second now and then. */
  private fun Random.someMoment(): Moment = Moment(moment("2027-01-01T08:00:00Z").instant + nextInt(60).minutes)
}
