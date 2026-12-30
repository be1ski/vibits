package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.memos.domain.repository.MemoStorageManager

@Inject
class ResetAppWithMemosUseCase(
  private val resetApp: ResetAppUseCase,
  private val memoStorageManager: MemoStorageManager,
) {
  suspend operator fun invoke() {
    // Memos first: if clearing them fails, credentials, preferences, mode and onboarding stay as they were.
    memoStorageManager.clearAll()
    resetApp()
  }
}
