package space.be1ski.vibits.feature.sync.domain.repository

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.memos.domain.model.Memo

/**
 * Interface for offline-first memo operations.
 * A change is only queued for sync; reads lay the unsent changes over the cached server memos.
 */
interface OfflineFirstMemoOperations {
  /**
   * Queues a new memo for sync.
   * Returns the memo with its final name.
   */
  suspend fun createMemoLocally(content: String): Memo

  /**
   * Queues a new text of a memo for sync, together with the text the change was made on.
   * @param memo as the caller saw it
   * Returns the memo as [getCachedMemos] has it with this change. A sync can have given it another name than [memo] has.
   */
  suspend fun updateMemoLocally(
    memo: Memo,
    content: String,
  ): Memo

  /**
   * Queues the deletion of a memo for sync, together with the text the user deletes. Marks that wait for its day stay queued.
   * @param memo as the caller saw it
   * @return the name of the deleted memo. A sync can have given it another one than [memo] has
   */
  suspend fun deleteMemoLocally(memo: Memo): String

  /**
   * Queues habit marks of a day for sync, but only those that [getCachedMemos] does not show yet. Without a list of the
   * server it queues all of them.
   * Marks that wait already take them in, unless a later change would hide them.
   * @return one result for each memo of [getCachedMemos] that they change. Only [SaveDailyMemoResult.DeleteNotConfirmed],
   * and nothing queued, when one of these memos would go and the user has not agreed to that
   */
  suspend fun queueMarks(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    isDeleteConfirmed: Boolean,
  ): List<SaveDailyMemoResult>

  /**
   * Returns the cached server memos with the unsent changes laid over them.
   */
  suspend fun getCachedMemos(): List<Memo>

  /**
   * Rejected changes count too: they still hold the user's text.
   * Waits for a local write in progress, whose change is not in the queue yet.
   */
  suspend fun hasUnsentChanges(): Boolean

  /**
   * Clears all online mode data (cache and pending operations). A running sync ends with an error and stores nothing.
   * @param afterwards stores the credentials the empty data belongs to. No sync starts between the clearing and its end.
   * It does not run when the clearing fails; when it fails itself, the data is cleared and the caller gets its exception.
   */
  suspend fun clearOnlineData(afterwards: () -> Unit)

  /**
   * Clears the online data unless there are unsent changes, as [hasUnsentChanges] counts them.
   * No local write comes between the look at them and the clearing.
   * @param afterwards as in [clearOnlineData]; it does not run when the data stays
   * @return whether the data was cleared
   */
  suspend fun clearOnlineDataIfSent(afterwards: () -> Unit): Boolean
}
