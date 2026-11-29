package space.be1ski.vibits.feature.memos.presentation.effect

sealed interface MemosEffect {
  sealed interface Credentials : MemosEffect

  sealed interface Load : MemosEffect

  sealed interface Write : MemosEffect

  sealed interface Sync : MemosEffect

  data object LoadCredentials : Credentials

  data class SaveCredentials(
    val baseUrl: String,
    val token: String,
  ) : Credentials

  data object LoadCachedMemos : Load

  data class LoadRemoteMemos(
    val generation: Int,
  ) : Load

  /** Refresh memos from cache, always updating state. */
  data object RefreshMemos : Load

  data class CreateMemo(
    val content: String,
    val attemptId: Int?,
  ) : Write

  data class UpdateMemo(
    val name: String,
    val content: String,
    val attemptId: Int?,
  ) : Write

  data class DeleteMemo(
    val name: String,
  ) : Write

  data object PerformSync : Sync

  /** Sync without the debounce delay, for an explicit Retry. */
  data object PerformSyncNow : Sync

  /** Force sync with local changes overwriting server. */
  data object ForceLocalSync : Sync

  /** Drop the conflicting operations the user saw, then sync the remaining ones. */
  data class ForceServerSync(
    val operationIds: Set<String>,
  ) : Sync

  data object LoadSyncStatus : Sync

  data object ObserveSyncStatus : Sync
}
