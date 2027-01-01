package space.be1ski.vibits.feature.homescreen.presentation.view

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import kotlin.random.Random

/** The records the pictures are taken of: a list of eight habits, most days with some of them done, and a note now and then. */
internal object DemoYear {
  val lastDay = LocalDate(2024, 12, 15)
  private val firstDay = LocalDate(2024, 1, 1)

  val habits =
    listOf(
      Habit("water", "Drink Water", "#2196F3"),
      Habit("meditation", "Meditation", "#9C27B0"),
      Habit("exercise", "Exercise", "#4CAF50"),
      Habit("reading", "Reading", "#FF9800"),
      Habit("walking", "10K Steps", "#00BCD4"),
      Habit("learning", "Learning", "#E91E63"),
      Habit("no_sugar", "No Sugar", "#F44336"),
      Habit("early_sleep", "Sleep by 11pm", "#607D8B"),
    )

  val journal: Journal by lazy {
    val random = Random(42)
    val days = mutableListOf<Day>()
    val thoughts = mutableListOf<Thought>()
    generateSequence(firstDay) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= lastDay }.forEach { date ->
      val done = habits.filter { random.nextFloat() < 0.5f }
      if (done.isNotEmpty()) days += Day(date, done.map { Mark(it.id, done = true) })
      if (random.nextFloat() < 0.3f) {
        val note = listOf("Great day!", "Feeling productive", "Need more rest", "Good progress").random(random)
        thoughts += Thought("note $date", "Day note for $date - $note", moment("${date}T12:00:00Z"), hiddenContent = false)
      }
    }
    Journal(listOf(HabitList("list", moment("${firstDay}T00:00:00Z"), habits)), days, thoughts)
  }
}
