package space.be1ski.vibits.feature.homescreen.presentation.effect

import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab

sealed interface AppEffect {
  data class SavePostsTimeRangeTab(
    val tab: TimeRangeTab,
  ) : AppEffect
}
