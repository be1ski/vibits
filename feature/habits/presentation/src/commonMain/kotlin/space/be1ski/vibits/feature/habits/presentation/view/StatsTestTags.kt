package space.be1ski.vibits.feature.habits.presentation.view

import kotlinx.datetime.LocalDate

object StatsTestTags {
  const val STATS_SCREEN = "stats_screen"
  const val HABITS_CONFIG_DIALOG = "habits_config_dialog"
  const val EDIT_CONFIG_WARNING_DIALOG = "habits_edit_config_warning_dialog"
  const val EMPTY_DELETE_DIALOG = "habits_empty_delete_dialog"
  const val SINGLE_TOGGLE_DIALOG = "habits_single_toggle_dialog"
  const val WEEK_MATRIX = "habits_week_matrix"
  const val PERIOD_LOADING = "period_loading"
  const val SUMMARY_MAP = "stats_summary_map"
  const val WEEKLY_CHART = "stats_weekly_chart"
  const val HABIT_PICKER = "stats_habit_picker"
  const val SELECTED_HABIT_CHART = "stats_selected_habit_chart"

  fun habitMap(tag: String) = "stats_habit_map_$tag"

  fun habitDot(tag: String) = "stats_habit_dot_$tag"

  fun dayHeading(date: LocalDate) = "stats_day_heading_$date"
}
