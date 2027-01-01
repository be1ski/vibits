package space.be1ski.vibits.feature.journal.domain

import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Meta
import kotlin.time.Instant

/** What the screens show. */
data class JournalView(
  val journal: Journal,
  val owner: String?,
  val unsent: List<Unsent>,
  val state: SyncState,
  /** While it is false, [journal] is not to be shown, not even as an empty one. */
  val loaded: Boolean,
  val meta: Meta?,
  /** When the last pass ended, null before the first one. */
  val passEndedAt: Instant?,
)

/** Before anything was read. */
val unreadView =
  JournalView(
    journal = emptyJournal,
    owner = null,
    unsent = emptyList(),
    state = SyncState.Running,
    loaded = false,
    meta = null,
    passEndedAt = null,
  )

sealed interface SyncState {
  data object Idle : SyncState

  data object Running : SyncState

  data object NoConnection : SyncState

  data object Key : SyncState

  data class Storage(
    val reason: String,
  ) : SyncState

  data object OtherData : SyncState

  data object Unreadable : SyncState
}

/** Why an entry is held, in the form the screens need. */
sealed interface Held {
  /** [now] is null when the thought was deleted elsewhere. */
  data class ThoughtChanged(
    val now: String?,
  ) : Held

  data class ListChanged(
    val now: HabitList?,
  ) : Held

  /** [error] is null when it does not read, as with a [code] this version does not know. Without a code that is `unknown`. */
  data class Refused(
    val code: String,
    val error: ApiError?,
  ) : Held
}
