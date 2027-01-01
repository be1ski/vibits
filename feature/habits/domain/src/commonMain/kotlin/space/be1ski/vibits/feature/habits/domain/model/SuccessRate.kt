package space.be1ski.vibits.feature.habits.domain.model

import space.be1ski.vibits.contract.percent

data class SuccessRate(
  val completed: Int,
  val total: Int,
) {
  /** 0 also for a period with nothing to count. */
  val percent: Int get() = percent(completed, total) ?: 0
}
