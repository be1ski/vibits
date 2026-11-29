package space.be1ski.vibits.feature.memos.domain.usecase

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.memos.domain.model.isConfigMemo
import space.be1ski.vibits.feature.memos.domain.model.isDailyMemo

object ClassifyPostTypeUseCase {
  operator fun invoke(memo: Memo): PostFilter {
    val content = memo.content.lowercase()

    return when {
      content.isConfigMemo() -> PostFilter.CONFIG
      content.isDailyMemo() -> PostFilter.HABIT_TRACKING
      else -> PostFilter.REGULAR
    }
  }
}
