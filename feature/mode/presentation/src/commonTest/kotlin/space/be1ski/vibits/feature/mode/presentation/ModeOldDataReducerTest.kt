package space.be1ski.vibits.feature.mode.presentation

import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.reducer.modeSelectionReducer
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import kotlin.test.Test

class ModeOldDataReducerTest {
  private val offered = ModeSelectionState(hasOldData = true)
  private val saving = offered.copy(isSavingOldData = true)

  @Test
  fun `when the old data is found then it is offered and an open question stays`() {
    val checked = CheckedCredentials(Credentials("https://b.example", "token-b"), account = "account-b")
    val question = ModeSelectionState(showCredentialsDialog = true, checked = checked, unsentToDrop = 3)
    modeSelectionReducer.test(question) {
      send(ModeSelectionAction.OldData.Found)

      assertState(question.copy(hasOldData = true))
      assertNoEffects()
    }
  }

  @Test
  fun `when the old data is saved again then the answer to the last press goes and the new one comes`() {
    modeSelectionReducer.test(offered.copy(isOldDataFailed = true)) {
      send(ModeSelectionAction.OldData.Save)
      assertState(saving)
      assertCommands(Command.SaveOldData)

      send(ModeSelectionAction.OldData.Saved("old.json"))
      assertState(offered.copy(oldDataFile = "old.json"))
    }
    modeSelectionReducer.test(offered.copy(oldDataFile = "old.json")) {
      send(ModeSelectionAction.OldData.Save)
      assertState(saving)

      send(ModeSelectionAction.OldData.SaveFailed)
      assertState(offered.copy(isOldDataFailed = true))
    }
  }

  @Test
  fun `when there is nothing to save or something runs then a press does nothing`() =
    listOf(
      ModeSelectionState(),
      saving,
      offered.copy(isSavingMode = true),
      offered.copy(isValidating = true),
      offered.copy(isConnecting = true),
    ).forEach { state ->
      modeSelectionReducer.test(state) {
        send(ModeSelectionAction.OldData.Save)

        assertState(state)
        assertNoEffects()
      }
    }

  @Test
  fun `when the old data is being saved then no way into a mode opens until its answer`() =
    listOf(ModeSelectionAction.OldData.Saved("old.json"), ModeSelectionAction.OldData.SaveFailed).forEach { answer ->
      modeSelectionReducer.test(saving) {
        send(ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE))
        send(ModeSelectionAction.Dialog.Show)
        assertState(saving)
        assertNoEffects()

        send(answer)
        send(ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE))
        assertState { isSavingMode }
        assertCommands(Command.SaveMode(AppMode.OFFLINE))
      }
    }

  @Test
  fun `when nothing is being saved then an answer does not count`() =
    listOf(ModeSelectionAction.OldData.Saved("old.json"), ModeSelectionAction.OldData.SaveFailed).forEach { answer ->
      modeSelectionReducer.test(offered) {
        send(answer)

        assertState(offered)
        assertNoEffects()
      }
    }
}
