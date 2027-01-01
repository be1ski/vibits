package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.Journals

/** [initialMode] only says which journal is there first: reading begins with [enter], in [scope], which is that of the app. */
class JournalsImpl(
  private val online: JournalRepository,
  private val offline: JournalRepository,
  private val demo: () -> JournalRepository,
  private val scope: CoroutineScope,
  initialMode: AppMode,
) : Journals {
  private val entered = MutableStateFlow(journalOf(initialMode))
  override val current: StateFlow<JournalRepository> = entered.asStateFlow()

  override fun enter(mode: AppMode) {
    val journal = journalOf(mode)
    entered.value = journal
    // Put off, a reading that was asked for before a deletion would begin behind it and open the journal anew
    scope.launch(start = CoroutineStart.UNDISPATCHED) { journal.synchronize() }
  }

  private fun journalOf(mode: AppMode): JournalRepository =
    when (mode) {
      AppMode.ONLINE, AppMode.NOT_SELECTED -> online
      AppMode.OFFLINE -> offline
      AppMode.DEMO -> demo()
    }
}
