package space.be1ski.vibits.feature.habits.presentation.view.components

import kotlinx.datetime.LocalDate

object ContributionGridTestTags {
  const val WEEKS = "contribution_weeks"
  const val TIMELINE = "contribution_timeline"

  fun week(startDate: LocalDate): String = "contribution_week_$startDate"

  fun label(index: Int): String = "contribution_label_$index"
}
