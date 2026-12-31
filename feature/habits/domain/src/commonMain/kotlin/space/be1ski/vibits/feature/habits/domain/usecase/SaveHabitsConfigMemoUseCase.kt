package space.be1ski.vibits.feature.habits.domain.usecase

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.model.SaveConfigMemoResult
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository

private const val TAG = "SaveHabitsConfigMemo"

@Inject
@SingleIn(AppScope::class)
class SaveHabitsConfigMemoUseCase(
  private val memosRepository: MemosRepository,
) {
  /**
   * @param openedMemo Config memo of today when the user opened the settings, null when there was none
   */
  suspend operator fun invoke(
    content: String,
    openedMemo: Memo?,
  ): SaveConfigMemoResult =
    runSuspendCatching {
      val memo =
        when {
          // Not there at the opening, so the change was not made on its text: an empty base makes the sync ask.
          openedMemo == null -> memoOfToday(memosRepository.cachedMemos())?.copy(content = "")
          // Midnight has passed since the opening: settings of today from another device are not what the user has changed.
          memoOfToday(listOf(openedMemo)) == null -> null
          else -> openedMemo
        }

      if (memo != null) {
        Log.d(TAG, "Updating today's config memo: ${memo.name}")
        val updated = memosRepository.updateMemo(memo, content)
        SaveConfigMemoResult.Updated(updated)
      } else {
        Log.d(TAG, "No config memo for today, creating new one")
        val created = memosRepository.createMemo(content)
        SaveConfigMemoResult.Created(created)
      }
    }.getOrElse { e ->
      Log.e(TAG, "Failed to save config memo", e)
      SaveConfigMemoResult.Error(e)
    }

  private fun memoOfToday(memos: List<Memo>): Memo? {
    val entries = ExtractHabitsConfigUseCase(memos, TimeZoneContext.System.currentTimeZone())
    return ExtractHabitsConfigUseCase.memoOf(entries, currentLocalDate())
  }
}
