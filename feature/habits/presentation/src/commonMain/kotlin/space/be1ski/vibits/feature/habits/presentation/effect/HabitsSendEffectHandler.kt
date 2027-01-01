package space.be1ski.vibits.feature.habits.presentation.effect

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.HabitsDialogError
import space.be1ski.vibits.feature.journal.domain.Journals

/**
 * Hands the changes of the habit dialogs over one after another, in the order they were made. The save of a cancelled dialog
 * goes on while the next dialog sends its own: side by side, the older one could end last and bring back what the newer one replaced.
 */
class HabitsSendEffectHandler(
  private val journals: Journals,
) : EffectHandler<HabitsEffect.Send, HabitsAction> {
  private val mutex = Mutex()

  override fun invoke(effect: HabitsEffect.Send): Flow<HabitsAction> =
    actions {
      val isWritten = mutex.withLock { journals.current.value.send(effect.command, effect.owner) }
      emit(if (isWritten) HabitsAction.Response.Saved(effect.saveId) else HabitsAction.Response.NotSaved(effect.saveId, effect.error()))
    }

  private fun HabitsEffect.Send.error() = if (command is DeleteHabitList) HabitsDialogError.NOT_DELETED else HabitsDialogError.NOT_SAVED
}
