package space.be1ski.vibits.feature.homescreen.domain.usecase

import space.be1ski.vibits.feature.homescreen.domain.model.SuccessRateLevel
import kotlin.test.Test
import kotlin.test.assertEquals

class GetSuccessRateLevelUseCaseTest {
  @Test
  fun `when rate is 1 then returns GOOD`() {
    val result = GetSuccessRateLevelUseCase(100)

    assertEquals(SuccessRateLevel.GOOD, result)
  }

  @Test
  fun `when rate is 0_8 then returns GOOD`() {
    val result = GetSuccessRateLevelUseCase(80)

    assertEquals(SuccessRateLevel.GOOD, result)
  }

  @Test
  fun `when rate is 0_79 then returns MEDIUM`() {
    val result = GetSuccessRateLevelUseCase(79)

    assertEquals(SuccessRateLevel.MEDIUM, result)
  }

  @Test
  fun `when rate is 0_5 then returns MEDIUM`() {
    val result = GetSuccessRateLevelUseCase(50)

    assertEquals(SuccessRateLevel.MEDIUM, result)
  }

  @Test
  fun `when rate is 0_49 then returns BAD`() {
    val result = GetSuccessRateLevelUseCase(49)

    assertEquals(SuccessRateLevel.BAD, result)
  }

  @Test
  fun `when rate is 0 then returns BAD`() {
    val result = GetSuccessRateLevelUseCase(0)

    assertEquals(SuccessRateLevel.BAD, result)
  }
}
