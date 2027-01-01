package space.be1ski.vibits.feature.feed.presentation.state

import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DailyCommand
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.feature.journal.domain.Held
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.held

/** The buttons of a held entry, in the order they stand. */
enum class HeldAnswer { KEEP_MINE, EDIT, SEND_AGAIN, DISCARD }

private val codesOfText = setOf("too_long", "reserved_text")

fun Unsent.heldAnswers(): List<HeldAnswer> =
  when (val held = held()) {
    null -> emptyList()
    is Held.ThoughtChanged -> listOfNotNull(HeldAnswer.KEEP_MINE.takeIf { held.now != null }, HeldAnswer.DISCARD)
    is Held.ListChanged -> listOf(HeldAnswer.DISCARD)
    is Held.Refused ->
      listOfNotNull(
        HeldAnswer.EDIT.takeIf { command is PutThought && held.code in codesOfText },
        HeldAnswer.SEND_AGAIN,
        HeldAnswer.DISCARD,
      )
  }

/** My edit or deletion as a new command on the text that is there now, null for an entry without [HeldAnswer.KEEP_MINE]. */
internal fun Unsent.mineOverNow(newId: String): Command? {
  val now = (held() as? Held.ThoughtChanged)?.now ?: return null
  return when (val mine = command) {
    is PutThought -> mine.copy(id = newId, base = now)
    is DeleteThought -> mine.copy(id = newId, base = now)
    is DailyCommand, is ElapsedCommand -> null
  }
}

/** My command with another text, null for an entry without [HeldAnswer.EDIT]. */
internal fun Unsent.mineWithText(
  newId: String,
  text: String,
): Command? = (command as? PutThought)?.takeIf { HeldAnswer.EDIT in heldAnswers() }?.copy(id = newId, text = text)

/**
 * Whether the button of [entry] is on. After a conflict on a list the person makes the change again on what is there then, and only
 * an idle state says that the lists were read after the conflict.
 */
fun FeedState.canDiscard(entry: Unsent): Boolean = view.state == SyncState.Idle || entry.held() !is Held.ListChanged

fun FeedState.canDiscardAll(): Boolean = held.all(::canDiscard)
