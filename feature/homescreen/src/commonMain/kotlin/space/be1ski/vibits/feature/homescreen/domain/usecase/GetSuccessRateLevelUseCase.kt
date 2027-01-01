package space.be1ski.vibits.feature.homescreen.domain.usecase

import space.be1ski.vibits.feature.homescreen.domain.model.SuccessRateLevel

private const val GOOD_THRESHOLD = 80
private const val MEDIUM_THRESHOLD = 50

object GetSuccessRateLevelUseCase {
  operator fun invoke(percent: Int): SuccessRateLevel =
    when {
      percent >= GOOD_THRESHOLD -> SuccessRateLevel.GOOD
      percent >= MEDIUM_THRESHOLD -> SuccessRateLevel.MEDIUM
      else -> SuccessRateLevel.BAD
    }
}
