package space.be1ski.vibits.feature.habits.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.parseDailyDateFromContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.memos.domain.usecase.ClassifyPostTypeUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/** Every memo format the app or the vibits skill has written keeps its meaning. */
class StoredMemoFormatsTest {
  private val habits = setOf("#habits/gym", "#habits/reading")

  @Test
  fun `when legacy daily memo has checkboxes with singular habit tags then checked habit is done and card shows text`() {
    val content = "#daily 2026-01-12\n\n- [x] #habit/gym\n- [ ] #habit/reading\n"

    assertDaily(content, LocalDate(2026, 1, 12), setOf("#habits/gym"), TrackingCard.TEXT)
  }

  @Test
  fun `when daily memo has checked checkboxes then checked habits are done`() {
    val content = "#habits/daily 2026-01-13\n\n- [x] #habits/gym\n- [x] #habits/reading\n"

    assertDaily(content, LocalDate(2026, 1, 13), setOf("#habits/gym", "#habits/reading"), TrackingCard.SUMMARY)
  }

  @Test
  fun `when daily memo has plain tags then known habits are done`() {
    val content = "#habits/daily 2026-11-29\n\n#habits/gym\n#habits/unknown\n"

    assertDaily(content, LocalDate(2026, 11, 29), setOf("#habits/gym"), TrackingCard.SUMMARY)
  }

  @Test
  fun `when daily memo has no tags then nothing is done`() {
    assertDaily("#habits/daily 2026-11-29\n\n", LocalDate(2026, 11, 29), emptySet(), TrackingCard.SUMMARY)
  }

  @Test
  fun `when demo daily memo has no trailing newline then its habits are done`() {
    assertDaily(
      "#habits/daily 2026-11-29\n\n#habits/gym\n#habits/reading",
      LocalDate(2026, 11, 29),
      habits,
      TrackingCard.SUMMARY,
    )
  }

  @Test
  fun `when legacy config has singular habit tags then tags are normalized`() {
    val content = "#habits_config\n\nGym | #habit/gym\nReading | #habit/reading\n"

    assertConfig(content, listOf("Gym" to "#habits/gym", "Reading" to "#habits/reading"))
  }

  @Test
  fun `when config has label and tag lines then habits are parsed`() {
    assertConfig("#habits/config\n\nGym | #habits/gym\n", listOf("Gym" to "#habits/gym"))
  }

  @Test
  fun `when config has label tag and color lines then habits and colors are parsed`() {
    val content = "#habits/config\n\nGym | #habits/gym | #4CAF50\nReading | #habits/reading | #2196F3\n"

    assertConfig(content, listOf("Gym" to "#habits/gym", "Reading" to "#habits/reading"))
    assertEquals(
      listOf(HabitColor(0xFF4CAF50), HabitColor(0xFF2196F3)),
      parseConfigFromContent(content).map { it.color },
    )
  }

  @Test
  fun `when onboarding config has no blank line and no trailing newline then habit is parsed`() {
    assertConfig("#habits/config\nWater | #habits/water | #2196F3", listOf("Water" to "#habits/water"))
  }

  @Test
  fun `when demo config has no trailing newline then habits are parsed`() {
    val content = "#habits/config\n\ngym | #habits/gym | #FF9800\nreading | #habits/reading | #2196F3"

    assertConfig(content, listOf("gym" to "#habits/gym", "reading" to "#habits/reading"))
  }

  private fun assertDaily(
    content: String,
    date: LocalDate,
    done: Set<String>,
    card: TrackingCard,
  ) {
    assertEquals(PostFilter.HABIT_TRACKING, ClassifyPostTypeUseCase(Memo(name = "memos/daily", content = content)))
    assertEquals(date, parseDailyDateFromContent(content))
    assertEquals(done, extractCompletedHabits(content, habits))
    assertEquals(if (card == TrackingCard.SUMMARY) date else null, extractDateFromTrackingContent(content))
  }

  private enum class TrackingCard { SUMMARY, TEXT }

  private fun assertConfig(
    content: String,
    labelsAndTags: List<Pair<String, String>>,
  ) {
    val memo = Memo(name = "memos/config", content = content, createTime = Instant.parse("2026-11-29T12:00:00Z"))

    assertEquals(PostFilter.CONFIG, ClassifyPostTypeUseCase(memo))
    assertEquals(null, parseDailyDateFromContent(content))
    assertEquals(labelsAndTags, parseConfigFromContent(content).map { it.label to it.tag })
    assertEquals(
      labelsAndTags,
      ExtractHabitsConfigUseCase(listOf(memo), TimeZone.UTC).single().habits.map { it.label to it.tag },
    )
  }
}
