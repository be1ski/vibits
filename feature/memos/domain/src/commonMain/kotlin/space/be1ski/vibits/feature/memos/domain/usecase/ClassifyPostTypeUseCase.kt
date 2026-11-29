package space.be1ski.vibits.feature.memos.domain.usecase

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemoHeader
import space.be1ski.vibits.feature.memos.domain.model.PostFilter

object ClassifyPostTypeUseCase {
  operator fun invoke(memo: Memo): PostFilter =
    when (MemoHeader.parse(memo.content)) {
      is MemoHeader.Config -> PostFilter.CONFIG
      is MemoHeader.Daily -> PostFilter.HABIT_TRACKING
      null -> PostFilter.REGULAR
    }
}
