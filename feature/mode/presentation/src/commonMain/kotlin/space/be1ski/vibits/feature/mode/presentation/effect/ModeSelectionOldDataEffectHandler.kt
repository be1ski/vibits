package space.be1ski.vibits.feature.mode.presentation.effect

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.core.elm.EffectHandler
import space.be1ski.vibits.core.elm.actions
import space.be1ski.vibits.core.platform.export.FileExporter
import space.be1ski.vibits.core.platform.storage.OldOfflineData
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import kotlin.time.Clock

private const val TAG = "ModeOldDataEffect"
private const val TO_THE_SECOND = "2027-01-01T00:00:00".length

@Inject
class ModeSelectionOldDataEffectHandler(
  private val oldOfflineData: OldOfflineData,
  private val fileExporter: FileExporter,
  private val clock: Clock,
) : EffectHandler<ModeSelectionEffect.Command.OldData, ModeSelectionAction> {
  override fun invoke(command: ModeSelectionEffect.Command.OldData): Flow<ModeSelectionAction> =
    when (command) {
      ModeSelectionEffect.Command.LookForOldData -> handleLook()
      ModeSelectionEffect.Command.SaveOldData -> handleSave()
    }

  private fun handleLook(): Flow<ModeSelectionAction> =
    actions {
      val isThere =
        runSuspendCatching { oldOfflineData.isThere() }
          .onFailure { Log.w(TAG, "Looking for the old offline data failed: ${it.logName()}") }
          .getOrNull()
      // Offered in doubt too: a press for nothing gets an answer, and data that is not offered looks lost
      if (isThere != false) emit(ModeSelectionAction.OldData.Found)
    }

  private fun handleSave(): Flow<ModeSelectionAction> =
    actions {
      val file = readText()?.let { export(it) }
      emit(if (file == null) ModeSelectionAction.OldData.SaveFailed else ModeSelectionAction.OldData.Saved(file))
    }

  private suspend fun readText(): String? =
    runSuspendCatching {
      // The file would hold another character in the place of a broken one, and look like a copy
      oldOfflineData.text().also { it.encodeToByteArray(throwOnInvalidSequence = true) }
    }.onFailure { Log.e(TAG, "The old offline data does not read: ${it.logName()}") }
      .getOrNull()
      ?.ifEmpty {
        Log.e(TAG, "The old offline data is empty")
        null
      }

  private suspend fun export(text: String): String? =
    runSuspendCatching { checkNotNull(fileExporter.export(fileName(), text)) }
      .onFailure { Log.e(TAG, "The old offline data was read but not exported: ${it.logName()}") }
      .getOrNull()

  private fun fileName(): String {
    val time =
      clock
        .now()
        .toString()
        .take(TO_THE_SECOND)
        .replace(":", "-")
    return "vibits_old_$time.json"
  }
}
