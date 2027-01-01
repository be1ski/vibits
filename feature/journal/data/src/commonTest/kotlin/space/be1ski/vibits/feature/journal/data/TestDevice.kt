package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal const val ACCOUNT = "account-1"
internal val connection = Credentials("https://vibits.example", "key")

/** The app on one device, in virtual time. A second one over the same [documents] is the app after a restart. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class TestDevice(
  test: TestScope,
  api: VibitsApi,
  documents: Documents = FakeDocuments(),
  scope: CoroutineScope = test.backgroundScope,
) {
  var connection: Credentials? = space.be1ski.vibits.feature.journal.data.connection
  var sendDelay: Duration = 10.seconds

  /** What they throw is the failure of the look at the one or the other of the two above. */
  var beforeConnection: () -> Unit = {}
  var beforeDelay: () -> Unit = {}
  private val clock =
    object : Clock {
      override fun now(): Instant = startOfTest + test.currentTime.milliseconds
    }
  val journal =
    ServerJournal(
      api,
      documents,
      connection = { connection.also { beforeConnection() } },
      sendDelay = { sendDelay.also { beforeDelay() } },
      scope,
      clock,
    )
  val view: JournalView get() = journal.view.value

  suspend fun send(command: Command): Boolean = journal.send(command, ACCOUNT)
}

internal val startOfTest = moment("2027-01-05T08:00:00Z").instant

internal val reading = habitList("2026-12-01T07:00:00Z", "reading" to "Reading")
internal val river = thought("The river was high.", "2027-01-04T17:20:00Z")

/** What the server has when a test begins. */
internal val firstJournal = journal(lists = listOf(reading), days = listOf(day("2027-01-04", "reading")), thoughts = listOf(river))

internal fun marks(
  id: String,
  vararg marks: Pair<String, Boolean>,
  date: String = "2027-01-05",
) = SetMarks(id, LocalDate.parse(date), marks.map { (habit, isDone) -> Mark(habit, isDone) })

internal fun newThought(
  id: String,
  text: String,
  thought: String = "thought of $id",
) = PutThought(id, thought, text, moment("2027-01-05T07:00:00Z"), base = null)

internal fun edit(
  id: String,
  of: Thought,
  text: String,
) = PutThought(id, of.id, text, of.writtenAt, base = of.text)

internal fun deletion(
  id: String,
  of: Thought,
) = DeleteThought(id, of.id, base = of.text)

internal fun newList(
  id: String,
  base: HabitList?,
  vararg habits: String,
) = PutHabitList(id, "list of $id", moment("2027-01-05T06:30:00Z"), habits.map { Habit(it, it, "#4CAF50") }, base?.habits)
