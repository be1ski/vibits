package space.be1ski.vibits.feature.habits.domain.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ActivitySummaryTest {
  private val water = HabitConfig(tag = "water", label = "Water", color = HabitColor(0L))
  private val gymDone = HabitStatus(tag = "gym", label = "Gym", done = true)
  private val waterDone = HabitStatus(tag = "water", label = "Water", done = true)
  private val waterMissed = HabitStatus(tag = "water", label = "Water", done = false)

  /** One day for each list of statuses, from 1 January on. */
  private fun weekOf(vararg statuses: List<HabitStatus>): ActivitySummary {
    val days =
      statuses.mapIndexed { index, dayStatuses ->
        val done = dayStatuses.count { it.done }
        ContributionDay(
          date = LocalDate(2024, 1, index + 1),
          count = done,
          totalHabits = dayStatuses.size,
          completionRatio = done.toFloat() / dayStatuses.size,
          habitStatuses = dayStatuses,
          day = null,
          inRange = true,
        )
      }
    val week = ActivityWeek(startDate = LocalDate(2024, 1, 1), days = days, weeklyCount = days.sumOf { it.count })
    return ActivitySummary(weeks = listOf(week), maxDaily = 2, maxWeekly = week.weeklyCount)
  }

  private fun createTestData(): ActivitySummary {
    val days =
      listOf(
        ContributionDay(
          date = LocalDate(2024, 1, 1),
          count = 3,
          totalHabits = 2,
          completionRatio = 1f,
          habitStatuses = emptyList(),
          day = null,
          inRange = true,
        ),
        ContributionDay(
          date = LocalDate(2024, 1, 2),
          count = 5,
          totalHabits = 2,
          completionRatio = 1f,
          habitStatuses = emptyList(),
          day = null,
          inRange = true,
        ),
        ContributionDay(
          date = LocalDate(2024, 1, 3),
          count = 2,
          totalHabits = 2,
          completionRatio = 0.5f,
          habitStatuses = emptyList(),
          day = null,
          inRange = true,
        ),
        ContributionDay(
          date = LocalDate(2024, 1, 4),
          count = 0,
          totalHabits = 0,
          completionRatio = 0f,
          habitStatuses = emptyList(),
          day = null,
          inRange = false,
        ),
      )
    val week = ActivityWeek(startDate = LocalDate(2024, 1, 1), days = days, weeklyCount = 10)
    return ActivitySummary(weeks = listOf(week), maxDaily = 5, maxWeekly = 10)
  }

  @Test
  fun `when lastSevenDays then returns only in-range days`() {
    val data = createTestData()

    val result = data.lastSevenDays()

    assertEquals(3, result.size)
    assertEquals(LocalDate(2024, 1, 1), result[0].date)
    assertEquals(LocalDate(2024, 1, 2), result[1].date)
    assertEquals(LocalDate(2024, 1, 3), result[2].date)
  }

  @Test
  fun `when lastSevenDays with more than 7 days then takes last 7`() {
    val days =
      (1..10).map { day ->
        ContributionDay(
          date = LocalDate(2024, 1, day),
          count = 1,
          totalHabits = 1,
          completionRatio = 1f,
          habitStatuses = emptyList(),
          day = null,
          inRange = true,
        )
      }
    val week = ActivityWeek(startDate = LocalDate(2024, 1, 1), days = days, weeklyCount = 10)
    val data = ActivitySummary(weeks = listOf(week), maxDaily = 1, maxWeekly = 10)

    val result = data.lastSevenDays()

    assertEquals(7, result.size)
    assertEquals(LocalDate(2024, 1, 4), result[0].date)
    assertEquals(LocalDate(2024, 1, 10), result[6].date)
  }

  @Test
  fun `when findDayByDate with existing date then returns day`() {
    val data = createTestData()

    val result = data.findDayByDate(LocalDate(2024, 1, 2))

    assertNotNull(result)
    assertEquals(LocalDate(2024, 1, 2), result.date)
    assertEquals(5, result.count)
  }

  @Test
  fun `when findDayByDate with missing date then returns null`() {
    val data = createTestData()

    val result = data.findDayByDate(LocalDate(2024, 12, 31))

    assertNull(result)
  }

  @Test
  fun `when forHabit with matching habit then filters correctly`() {
    val habit = HabitConfig(tag = "exercise", label = "Exercise", color = HabitColor(0L))
    val habitStatuses =
      listOf(
        HabitStatus(tag = "exercise", label = "Exercise", done = true),
        HabitStatus(tag = "reading", label = "Reading", done = false),
      )
    val days =
      listOf(
        ContributionDay(
          date = LocalDate(2024, 1, 1),
          count = 2,
          totalHabits = 2,
          completionRatio = 0.5f,
          habitStatuses = habitStatuses,
          day = null,
          inRange = true,
        ),
      )
    val week = ActivityWeek(startDate = LocalDate(2024, 1, 1), days = days, weeklyCount = 2)
    val data = ActivitySummary(weeks = listOf(week), maxDaily = 2, maxWeekly = 2)

    val result = data.forHabit(habit)

    assertEquals(1, result.weeks.size)
    assertEquals(1, result.weeks[0].days.size)
    val day = result.weeks[0].days[0]
    assertEquals(1, day.count)
    assertEquals(1, day.totalHabits)
    assertEquals(1f, day.completionRatio)
    assertEquals(1, day.habitStatuses.size)
    assertEquals("exercise", day.habitStatuses[0].tag)
  }

  @Test
  fun `when forHabit with non-matching habit then its day is not tracked`() {
    val habit = HabitConfig(tag = "meditation", label = "Meditation", color = HabitColor(0L))
    val habitStatuses =
      listOf(
        HabitStatus(tag = "exercise", label = "Exercise", done = true),
      )
    val days =
      listOf(
        ContributionDay(
          date = LocalDate(2024, 1, 1),
          count = 1,
          totalHabits = 1,
          completionRatio = 1f,
          habitStatuses = habitStatuses,
          day = null,
          inRange = true,
        ),
      )
    val week = ActivityWeek(startDate = LocalDate(2024, 1, 1), days = days, weeklyCount = 1)
    val data = ActivitySummary(weeks = listOf(week), maxDaily = 1, maxWeekly = 1)

    val result = data.forHabit(habit)

    assertEquals(1, result.weeks.size)
    val day = result.weeks[0].days[0]
    assertEquals(0, day.count)
    assertEquals(0, day.totalHabits)
    assertEquals(0f, day.completionRatio)
    assertEquals(emptyList(), day.habitStatuses)
  }

  @Test
  fun `when a day without a list has a mark of the habit then its map does not count it`() {
    val data = weekOf(listOf(gymDone))
    val withoutList = data.copy(weeks = data.weeks.map { week -> week.copy(days = week.days.map { it.copy(count = 0, totalHabits = 0) }) })
    val gym = HabitConfig(tag = gymDone.tag, label = gymDone.label, color = HabitColor(0L))

    val day = withoutList.forHabit(gym).weeks[0].days[0]

    assertEquals(0 to 0, day.count to day.totalHabits)
    assertEquals(0f, day.completionRatio)
    assertEquals(emptyList(), day.habitStatuses)
  }

  @Test
  fun `when a habit joins the set in the middle of the period then only the days since then are tracked`() {
    val data =
      weekOf(
        listOf(gymDone),
        listOf(gymDone),
        listOf(gymDone, waterDone),
        listOf(gymDone, waterMissed),
      )

    val result = data.forHabit(water)

    val days = result.weeks[0].days
    assertEquals(listOf(0 to 0, 0 to 0, 1 to 1, 0 to 1), days.map { it.count to it.totalHabits })
    assertEquals(listOf(0f, 0f, 1f, 0f), days.map { it.completionRatio })
    assertEquals(listOf(emptyList(), emptyList(), listOf(waterDone), listOf(waterMissed)), days.map { it.habitStatuses })
    assertEquals(1, result.weeks[0].weeklyCount)
  }

  @Test
  fun `when a habit was away in between then the days without it are not tracked`() {
    val data =
      weekOf(
        listOf(gymDone, waterMissed),
        listOf(gymDone),
        listOf(gymDone, waterDone),
      )

    val result = data.forHabit(water)

    val days = result.weeks[0].days
    assertEquals(listOf(0 to 1, 0 to 0, 1 to 1), days.map { it.count to it.totalHabits })
    assertEquals(listOf(listOf(waterMissed), emptyList(), listOf(waterDone)), days.map { it.habitStatuses })
  }

  @Test
  fun `when a habit was renamed then its earlier days carry the present label`() {
    val data = weekOf(listOf(HabitStatus(tag = "water", label = "Two glasses", done = true)))

    val result = data.forHabit(water)

    assertEquals(listOf(waterDone), result.weeks[0].days[0].habitStatuses)
  }

  @Test
  fun `when forHabit with no config then returns zero totals`() {
    val habit = HabitConfig(tag = "exercise", label = "Exercise", color = HabitColor(0L))
    val days =
      listOf(
        ContributionDay(
          date = LocalDate(2024, 1, 1),
          count = 0,
          totalHabits = 0,
          completionRatio = 0f,
          habitStatuses = emptyList(),
          day = null,
          inRange = true,
        ),
      )
    val week = ActivityWeek(startDate = LocalDate(2024, 1, 1), days = days, weeklyCount = 0)
    val data = ActivitySummary(weeks = listOf(week), maxDaily = 0, maxWeekly = 0)

    val result = data.forHabit(habit)

    assertEquals(1, result.weeks.size)
    val day = result.weeks[0].days[0]
    assertEquals(0, day.count)
    assertEquals(0, day.totalHabits)
    assertEquals(0, day.habitStatuses.size)
  }

  @Test
  fun `when forHabit then recalculates maxDaily and maxWeekly`() {
    val habit = HabitConfig(tag = "exercise", label = "Exercise", color = HabitColor(0L))
    val days1 =
      listOf(
        ContributionDay(
          date = LocalDate(2024, 1, 1),
          count = 2,
          totalHabits = 2,
          completionRatio = 0.5f,
          habitStatuses =
            listOf(
              HabitStatus(tag = "exercise", label = "Exercise", done = true),
              HabitStatus(tag = "reading", label = "Reading", done = false),
            ),
          day = null,
          inRange = true,
        ),
        ContributionDay(
          date = LocalDate(2024, 1, 2),
          count = 2,
          totalHabits = 2,
          completionRatio = 1f,
          habitStatuses =
            listOf(
              HabitStatus(tag = "exercise", label = "Exercise", done = true),
              HabitStatus(tag = "reading", label = "Reading", done = true),
            ),
          day = null,
          inRange = true,
        ),
      )
    val week = ActivityWeek(startDate = LocalDate(2024, 1, 1), days = days1, weeklyCount = 4)
    val data = ActivitySummary(weeks = listOf(week), maxDaily = 2, maxWeekly = 4)

    val result = data.forHabit(habit)

    assertEquals(1, result.maxDaily)
    assertEquals(2, result.maxWeekly)
  }
}
