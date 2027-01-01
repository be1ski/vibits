package space.be1ski.vibits.feature.mode.presentation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.platform.test.FakeFileExporter
import space.be1ski.vibits.core.platform.test.FakeOldOfflineData
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionOldDataEffectHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class ModeSelectionOldDataEffectHandlerTest {
  private val oldData = FakeOldOfflineData()
  private val exporter = FakeFileExporter()
  private val handler = ModeSelectionOldDataEffectHandler(oldData, exporter, FakeClock())
  private val failed = listOf<ModeSelectionAction>(ModeSelectionAction.OldData.SaveFailed)

  @Test
  fun `when the old data is there or nobody can tell then it is offered but not when there is none`() =
    runTest {
      mapOf<suspend () -> Boolean?, List<ModeSelectionAction>>(
        suspend { true } to listOf(ModeSelectionAction.OldData.Found),
        suspend { null } to listOf(ModeSelectionAction.OldData.Found),
        suspend { error("the browser refuses") } to listOf(ModeSelectionAction.OldData.Found),
        suspend { false } to emptyList(),
      ).forEach { (look, actions) ->
        oldData.look = look

        assertEquals(actions, handler(Command.LookForOldData).toList())
      }
    }

  @Test
  fun `when the old data is saved then its text goes out unchanged under a name with the time`() =
    runTest {
      val text = "\uFEFF{ \"memos\": [ Снег 🌨 \r\n"
      oldData.read = { text }

      val actions = handler(Command.SaveOldData).toList()

      assertEquals(listOf<ModeSelectionAction>(ModeSelectionAction.OldData.Saved("vibits_old_2026-12-31T10-00-00.json")), actions)
      assertEquals(listOf("vibits_old_2026-12-31T10-00-00.json" to text), exporter.exported)
    }

  @Test
  fun `when the old data does not read or is empty or holds half a character then that is a failure and no file goes out`() =
    runTest {
      listOf<suspend () -> String>({ error("gone") }, { "" }, { "{ half a character \uD83C" }).forEach { read ->
        oldData.read = read

        assertEquals(failed, handler(Command.SaveOldData).toList())
        assertEquals(emptyList(), exporter.exported)
      }
    }

  @Test
  fun `when the export fails then that is a failure`() =
    runTest {
      oldData.read = { "{}" }
      exporter.isFailing = true

      assertEquals(failed, handler(Command.SaveOldData).toList())
    }

  @Test
  fun `when the old data is not saved then the log tells at which step and quotes nothing`() =
    runTest {
      val records =
        listOf<suspend () -> String>({ error("my diary") }, { "" }, { "my diary" }).map { read ->
          oldData.read = read
          exporter.isFailing = true
          Log.clear()

          handler(Command.SaveOldData).toList()

          Log.export().also { assertFalse("my diary" in it, it) }
        }

      listOf("does not read", "is empty", "was read but not exported").forEachIndexed { index, step ->
        assertEquals(listOf(index), records.indices.filter { step in records[it] }, step)
      }
    }

  @Test
  fun `when the screen goes during the read then no answer comes`() =
    runTest {
      oldData.read = { throw CancellationException() }

      assertFailsWith<CancellationException> { handler(Command.SaveOldData).toList() }
    }
}
