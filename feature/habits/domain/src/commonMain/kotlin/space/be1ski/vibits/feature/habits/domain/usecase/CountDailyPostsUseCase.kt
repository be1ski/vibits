package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.isRegularPost

object CountDailyPostsUseCase {
  operator fun invoke(
    memos: List<Memo>,
    timeZone: TimeZone,
  ): Map<LocalDate, Int> =
    memos
      .filter { it.isRegularPost }
      .mapNotNull { parseMemoDate(it, timeZone) }
      .groupingBy { it }
      .eachCount()
}
