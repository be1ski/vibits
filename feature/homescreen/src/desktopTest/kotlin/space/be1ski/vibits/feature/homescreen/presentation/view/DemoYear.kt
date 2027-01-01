package space.be1ski.vibits.feature.homescreen.presentation.view

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.random.Random
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** The records the pictures are taken of: a list of eight habits, most days with some of them done, and a note now and then. */
internal object DemoYear {
  val lastDay = LocalDate(2024, 12, 15)
  private val firstDay = LocalDate(2024, 1, 1)
  private val firstInstant = Instant.parse("2024-01-01T00:00:00Z")

  val habits =
    listOf(
      HabitConfig(tag = "water", label = "Water", color = HabitColor(0xFF2196F3)),
      HabitConfig(tag = "meditation", label = "Meditation", color = HabitColor(0xFF9C27B0)),
      HabitConfig(tag = "exercise", label = "Exercise", color = HabitColor(0xFF4CAF50)),
      HabitConfig(tag = "reading", label = "Reading", color = HabitColor(0xFFFF9800)),
      HabitConfig(tag = "walking", label = "Walking", color = HabitColor(0xFF00BCD4)),
      HabitConfig(tag = "learning", label = "Learning", color = HabitColor(0xFFE91E63)),
      HabitConfig(tag = "no_sugar", label = "No Sugar", color = HabitColor(0xFFF44336)),
      HabitConfig(tag = "early_sleep", label = "Early Sleep", color = HabitColor(0xFF607D8B)),
    )

  /** The newest first. */
  val memos: List<Memo> by lazy { memosByTime().sortedByDescending { it.createTime } }

  private fun memosByTime(): List<Memo> {
    val random = Random(42)
    val memos = mutableListOf<Memo>()

    fun add(
      content: String,
      time: Instant,
    ) {
      memos += Memo(name = "memos/${memos.size + 1}", content = content, createTime = time)
    }

    add(
      content =
        "#habits/config\n\n" +
          habits.joinToString("") { "${it.label} | #habits/${it.tag} | #${it.color.argb.toString(16).takeLast(6).uppercase()}\n" },
      time = firstInstant,
    )
    generateSequence(firstDay) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= lastDay }.forEachIndexed { day, date ->
      val midnight = firstInstant + day.days
      val done = habits.filter { random.nextFloat() < 0.5f }
      if (done.isNotEmpty()) {
        add("#habits/daily $date\n\n" + done.joinToString("") { "#habits/${it.tag}\n" }, midnight + 8.hours)
      }
      if (random.nextFloat() < 0.3f) {
        val note = listOf("Great day!", "Feeling productive", "Need more rest", "Good progress").random(random)
        add("Day note for $date - $note", midnight + 12.hours)
      }
    }
    return memos
  }
}
