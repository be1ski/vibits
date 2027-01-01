package space.be1ski.vibits.feature.journal.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.Json
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.core.utils.habits.DemoHabit
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.oldestThoughtFirst
import kotlin.random.Random

private const val SEED = 42
private const val MONTHS_OF_HISTORY = 18
private const val LIST_TIME = "08:00"
private const val SKIPPED_DAY_CHANCE = 0.12f
private const val THOUGHT_CHANCE = 0.15f
private const val SEASON_MIDDLE_MONTH = 5
private const val SEASON_STEP = 0.01f
private const val MIN_RATE = 0.1f
private const val MAX_RATE = 0.98f
private val THOUGHT_TIMES = listOf("07:00", "09:00", "12:00", "14:00", "18:00", "21:00", "23:00")

private class DemoSpec(
  val habit: DemoHabit,
  val color: String,
  val rate: Float,
  val weekendModifier: Float,
)

private val SPECS =
  listOf(
    DemoSpec(DemoHabit.EXERCISE, color = "#4CAF50", rate = 0.85f, weekendModifier = 0.7f),
    DemoSpec(DemoHabit.READING, color = "#FF9800", rate = 0.70f, weekendModifier = 1.1f),
    DemoSpec(DemoHabit.MEDITATION, color = "#9C27B0", rate = 0.60f, weekendModifier = 1.0f),
    DemoSpec(DemoHabit.WATER, color = "#00BCD4", rate = 0.90f, weekendModifier = 0.95f),
    DemoSpec(DemoHabit.LEARNING, color = "#E91E63", rate = 0.50f, weekendModifier = 0.6f),
    DemoSpec(DemoHabit.WALKING, color = "#607D8B", rate = 0.65f, weekendModifier = 1.2f),
    DemoSpec(DemoHabit.NO_SUGAR, color = "#F44336", rate = 0.45f, weekendModifier = 0.8f),
    DemoSpec(DemoHabit.EARLY_SLEEP, color = "#2196F3", rate = 0.55f, weekendModifier = 0.7f),
  )

private val THOUGHT_TEXTS =
  listOf(
    "Quick thought: Need to organize my workspace tomorrow.",
    "Idea: Try the new coffee shop on 5th street.",
    "Note to self: Call dentist for appointment.",
    "Interesting article about productivity I found today.",
    "Weather is nice, should go for a walk later.",
    "Meeting notes from today's standup.",
    "Reminder: Pick up groceries on the way home.",
    "Book recommendation from a friend - need to check it out.",
    "Finished debugging that tricky issue finally!",
    "Planning the weekend trip - need to book hotel.",
    "New recipe to try: Thai curry with coconut milk.",
    "Watched a great documentary about space exploration.",
    "Phone battery dying too fast, might need replacement.",
    "Good conversation with team today about the project.",
    "Found a useful shortcut in the IDE today.",
  )

/** For one visit of Demo: a journal in memory that [LocalJournal] reads. */
fun demoDocuments(
  today: LocalDate,
  zone: TimeZone,
): Documents = MemoryDocuments(mutableMapOf(DocumentName.OFFLINE to Json.encodeToString(demoJournal(today, zone))))

/** The same history on every call with the same arguments. */
internal fun demoJournal(
  today: LocalDate,
  zone: TimeZone,
): Journal {
  fun moment(
    date: LocalDate,
    time: String,
  ) = Moment(LocalDateTime(date, LocalTime.parse(time)).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE))

  fun thought(
    id: String,
    text: String,
    writtenAt: Moment,
  ) = Thought(id = id, text = text, writtenAt = writtenAt, hiddenContent = false)

  fun sample(
    number: Int,
    daysAgo: Int,
    time: String,
    text: String,
  ) = thought("demo_note_$number", text, moment(today.minus(daysAgo, DateTimeUnit.DAY), time))

  val start = today.minus(MONTHS_OF_HISTORY, DateTimeUnit.MONTH)
  val random = Random(SEED)
  val days = mutableListOf<Day>()
  val thoughts =
    mutableListOf(
      sample(number = 1, daysAgo = 3, time = "14:00", text = "Weekly review: Good progress on meditation practice this week."),
      sample(
        number = 2,
        daysAgo = 10,
        time = "20:00",
        text = "Book finished: Atomic Habits by James Clear. Great insights on habit formation.",
      ),
      sample(number = 3, daysAgo = 7, time = "09:00", text = "New goal: Increase walking to 12K steps by end of month."),
    )
  for (date in generateSequence(start) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= today }) {
    if (random.nextFloat() >= SKIPPED_DAY_CHANCE) {
      val marks = random.marksOn(date)
      if (marks.isNotEmpty()) days += Day(date, marks)
    }
    // A thought of today could be written later than now.
    if (random.nextFloat() < THOUGHT_CHANCE && date < today) {
      val writtenAt = moment(date, THOUGHT_TIMES.random(random))
      thoughts += thought("demo_thought_$date", THOUGHT_TEXTS.random(random), writtenAt)
    }
  }
  val habits = SPECS.map { Habit(id = it.habit.id, label = it.habit.id.replace('_', ' '), color = it.color) }
  return Journal(
    lists = listOf(HabitList(id = "demo_list", since = moment(start, LIST_TIME), habits = habits)),
    days = days,
    thoughts = thoughts.sortedWith(oldestThoughtFirst),
  )
}

private fun Random.marksOn(date: LocalDate): List<Mark> {
  val isWeekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
  val season = 1.0f + (date.month.ordinal - SEASON_MIDDLE_MONTH) * SEASON_STEP
  return SPECS
    .filter {
      val rate = if (isWeekend) it.rate * it.weekendModifier else it.rate
      nextFloat() < (rate * season).coerceIn(MIN_RATE, MAX_RATE)
    }.map { Mark(it.habit.id, done = true) }
}
