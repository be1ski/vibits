package space.be1ski.vibits.feature.journal.domain.test

import kotlinx.coroutines.flow.MutableStateFlow
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.Journals

class FakeJournals(
  private val of: (AppMode) -> JournalRepository,
  mode: AppMode = AppMode.ONLINE,
) : Journals {
  override val current = MutableStateFlow(of(mode))

  override fun enter(mode: AppMode) {
    current.value = of(mode)
  }
}
