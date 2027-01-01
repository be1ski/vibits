package space.be1ski.vibits.exchange

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.extractDoneHabitTags
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractDailyMemosUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.parseDailyDateFromContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.isConfigPost
import space.be1ski.vibits.feature.memos.domain.model.isRegularPost
import space.be1ski.vibits.feature.sync.data.SyncDevice
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.model.dayMarks
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val MANY_QUESTIONS = 100

/** An installation of the released app with somebody who acts at random. */
internal class Device(
  exchange: Exchange,
  private val dice: Dice,
  private val ledger: Ledger,
) {
  private val remote = exchange.remote()
  private val app: SyncDevice = exchange.device(remote)
  private val observer = exchange.remote()

  /** What an editor shows that was opened a while ago. */
  private var opened: List<Memo> = emptyList()

  suspend fun reading() = readByReleasedApp(app.memos.cachedMemos())

  fun goOnline() {
    remote.isOffline = false
  }

  /** Anything but a synchronization. */
  suspend fun act() {
    val memos = app.memos.cachedMemos()
    val editable = if (dice.chance(20)) opened else memos
    val thoughts = editable.filter { it.isRegularPost }.sortedBy { it.createTime }
    when (dice.upTo(16)) {
      in 0..5 ->
        app.habits(
          requireNotNull(dice.oneOf(dice.dates)),
          dice.someHabits().associate {
            "#habits/$it" to dice.chance(50)
          },
          isDeleteConfirmed = true,
        )
      6 -> app.memos.createMemo(if (dice.chance(20)) dice.tooLongText() else dice.newText())
      7, 8 -> dice.oneOfLast(thoughts)?.let { app.memos.updateMemo(it, dice.newText()) }
      9 -> dice.oneOfLast(thoughts)?.let { app.memos.deleteMemo(it) }
      10, 11 -> saveList(editable)
      12 -> dice.oneOf(editable.filter { it.isConfigPost })?.let { app.memos.deleteMemo(it) }
      13 -> deleteDay(memos)
      14 -> opened = memos
      15 -> remote.isOffline = !remote.isOffline
    }
  }

  /** As the settings do it: the list of today is changed, otherwise a new one begins. */
  private suspend fun saveList(shown: List<Memo>) {
    dice.waitForNextList()
    val ofToday = ExtractHabitsConfigUseCase.memoOf(ExtractHabitsConfigUseCase(shown, dice.zone), dice.today())
    SaveHabitsConfigMemoUseCase(app.memos)(dice.newHabits().toListContent(), ofToday)
  }

  /** Only while nothing waits for this day, so that the record shown is the one in Memos. */
  private suspend fun deleteDay(memos: List<Memo>) {
    val (date, ofDay) = dice.oneOf(ExtractDailyMemosUseCase(memos).entries.toList()) ?: return
    if (app.queue.getAllOperations().none { date in it.dates() }) app.memos.deleteMemo(ofDay.first())
  }

  private fun SyncOperation.dates(): Set<LocalDate> = setOfNotNull(dayMarks()?.date, baseContent?.let(::parseDailyDateFromContent))

  /**
   * Synchronizes and answers what is asked. With [isLast] nothing that was refused is sent once more.
   * @return whether the device now has what Memos has, with nothing left to send
   */
  suspend fun sync(isLast: Boolean): Boolean {
    var result = arriving { performSync() }
    if (remote.isOffline) {
      assertIs<SyncResult.Error>(result)
      return false
    }
    var questions = 0
    while (true) {
      val conflict = assertIs<SyncResult.Success>(result, result.toString()).conflicts.firstOrNull() ?: break
      assertTrue(++questions < MANY_QUESTIONS, "The questions do not end")
      dice.count("questions of the app")
      result = answer(conflict)
    }
    val refused = app.queue.getAllOperations().filter { it.isRefused }
    if (refused.isNotEmpty() && (isLast || dice.chance(50))) {
      dice.count("refusals of Memos")
      if (!isLast && dice.chance(30)) {
        arriving { answerRefused(refused, RefusalChoice.SEND_AGAIN) }
      } else {
        arriving(givenUp = refused.map { it.id }.toSet()) { answerRefused(refused, RefusalChoice.DISCARD) }
      }
    }
    return app.queue.getAllOperations().isEmpty()
  }

  private suspend fun answer(conflict: SyncConflict): SyncResult {
    if (dice.chance(50)) {
      ledger.settled(textOf(conflict.serverMemo?.content))
      return arriving { resolveConflicts(listOf(conflict), ConflictChoice.KEEP_LOCAL) }
    }
    return arriving(givenUp = conflict.operationIds) { resolveConflicts(listOf(conflict), ConflictChoice.KEEP_SERVER) }
  }

  /** What leaves the queue during [call] has arrived, in the order of the queue, but for the changes that are [givenUp]. */
  private suspend fun arriving(
    givenUp: Set<String> = emptySet(),
    call: suspend SyncEngine.() -> SyncResult,
  ): SyncResult {
    val stored = observer.all()
    val waiting = app.queue.getAllOperations()
    val result = app.engine.call()
    val left = app.queue.getAllOperations().map { it.id }
    val arrived = waiting.filter { it.id !in left && it.id !in givenUp }
    arrived.forEach { note(it, stored) }
    // Who deletes a memo gives up all that the same device has written in it, even from an editor that was opened before.
    val deleted = arrived.filter { it.type == SyncOperationType.DELETE }.map { it.memoName }
    arrived.filter { it.memoName in deleted }.forEach { ledger.settled(textOf(it.content)) }
    return result
  }

  private fun note(
    operation: SyncOperation,
    stored: List<Memo>,
  ) {
    val marks = operation.dayMarks()
    if (marks != null) {
      marks.marks.forEach { (tag, isDone) -> ledger.mark(marks.date, habitOf(tag), isDone) }
      return
    }
    ledger.arrived(textOf(operation.content))
    ledger.settled(textOf(operation.baseContent))
    val date = operation.baseContent?.let(::parseDailyDateFromContent)
    if (date != null && stored.any { it.name == operation.memoName }) {
      val others = ExtractDailyMemosUseCase.forDate(stored, date).filter { it.name != operation.memoName }
      ledger.dayIsGone(date, others.flatMap { extractDoneHabitTags(it.content) }.map(::habitOf).toSet())
    }
  }
}
