package space.be1ski.vibits.feature.habits.domain.usecase

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.DailyMemo
import space.be1ski.vibits.feature.memos.domain.model.Memo

object ExtractDailyMemosUseCase {
  operator fun invoke(memos: List<Memo>): Map<LocalDate, DailyMemo> =
    memos
      .mapNotNull { memo ->
        parseDailyDateFromContent(memo.content)?.let { date -> date to DailyMemo(name = memo.name, content = memo.content) }
      }.toMap()

  fun forDate(
    memos: List<Memo>,
    date: LocalDate,
  ): DailyMemo? = invoke(memos)[date]
}
