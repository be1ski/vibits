package space.be1ski.vibits.feature.homescreen.presentation.view

import space.be1ski.vibits.feature.habits.domain.model.ActivityRange

object AppShellTestTags {
  const val LOADING_SCREEN = "app_loading_screen"
  const val FIRST_LOAD_FAILURE = "app_first_load_failure"
  const val BOTTOM_NAV_HABITS = "app_nav_habits"
  const val BOTTOM_NAV_STATS = "app_nav_stats"
  const val BOTTOM_NAV_FEED = "app_nav_feed"
  const val HABIT_EDITOR_DIALOG = "app_habit_editor_dialog"
  const val SIDEBAR_NAV_HABITS = "desktop_nav_habits"
  const val SIDEBAR_NAV_STATS = "desktop_nav_stats"
  const val SIDEBAR_NAV_FEED = "desktop_nav_feed"
  const val SIDEBAR_TRACK_TODAY = "desktop_track_today"
  const val SIDEBAR_NEW_MEMO = "desktop_new_memo"
  const val SIDEBAR_SETTINGS = "desktop_settings"
  const val SIDEBAR_UPDATE_PILL = "desktop_update_pill"
  const val PERIOD_LABEL = "period_label"
  const val PERIOD_PAGER = "period_pager"
  const val STATUS_REFUSED = "status_refused"
  const val STATUS_REFRESHING = "status_refreshing"
  const val STATUS_CALC_FAILED = "status_calc_failed"

  fun periodPageTag(range: ActivityRange): String = "period_page_$range"
}
