package space.be1ski.vibits.feature.memos.presentation.reducer

import space.be1ski.vibits.feature.habits.domain.usecase.parseDailyDateFromContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.writtenAt

private const val MILLIS_PER_DAY = 86400000L

// A sort reads its key at every comparison and this key parses the memo, so it is computed before the sort.
internal fun sortedMemos(memos: List<Memo>): List<Memo> =
  memos
    .map { memo -> memo to sortKey(memo) }
    .sortedByDescending { (_, key) -> key }
    .map { (memo, _) -> memo }

private fun sortKey(memo: Memo): Long {
  val trackingDate = parseDailyDateFromContent(memo.content)
  return if (trackingDate != null) {
    trackingDate.toEpochDays() * MILLIS_PER_DAY
  } else {
    memo.writtenAt?.toEpochMilliseconds() ?: Long.MIN_VALUE
  }
}
