package space.be1ski.vibits.feature.habits.presentation.view
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.model.ActivitySummary
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.journal.domain.Journal

/**
 * Public state holder for the stats screen.
 */
data class StatsScreenState(
  val journal: Journal,
  /** Whose [journal] this is. */
  val owner: String?,
  val range: ActivityRange,
  val activityMode: ActivityMode,
  val today: LocalDate,
  val demoMode: Boolean = false,
  val postsListExpanded: Boolean = false,
  val wideLayout: Boolean = false,
  val selectedHabitTag: String? = null,
)

internal data class HabitActivitySectionState(
  val habit: HabitConfig,
  val baseWeekData: ActivitySummary,
  val selectedDate: LocalDate?,
  val showWeekdayLegend: Boolean,
  val compactHeight: Boolean,
  val range: ActivityRange,
  val demoMode: Boolean,
  val today: LocalDate,
)

@Suppress("LongParameterList")
internal data class StatsScreenDerivedState(
  val state: StatsScreenState,
  val habitsState: HabitsState,
  val currentHabitsConfig: List<HabitConfig>,
  val weekData: ActivitySummary,
  val showWeekdayLegend: Boolean,
  val useCompactHeight: Boolean,
  val showLast7DaysMatrix: Boolean,
  val showHabitSections: Boolean,
  val useHabitPicker: Boolean,
  val selectedDay: ContributionDay?,
  val timeZone: TimeZone,
  val periodPosts: List<Thought>,
  val dateFormatter: DateFormatter,
)
