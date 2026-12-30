package space.be1ski.vibits.feature.memos.presentation.state

import space.be1ski.vibits.feature.memos.domain.model.Memo

/** Unsaved [content] of an edit that started from [memo], which may be older than the memo in the list. */
data class EditDraft(
  val memo: Memo,
  val content: String,
)
