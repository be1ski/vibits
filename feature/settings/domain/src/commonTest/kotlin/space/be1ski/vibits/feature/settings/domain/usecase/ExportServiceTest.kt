package space.be1ski.vibits.feature.settings.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.platform.test.FakeFileExporter
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.journal.domain.test.FakeOfflineData
import space.be1ski.vibits.feature.settings.domain.model.ExportResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class ExportServiceTest {
  private val files = FakeFileExporter()
  private val offlineData = FakeOfflineData()
  private val service = ExportService(files, offlineData, FakeClock())

  @Test
  fun `when the log is exported then its file is named after the moment`() {
    Log.clear()
    Log.i("Test", "a line of the log")

    assertEquals(ExportResult.Success("logs_2026-12-31T10-00-00.txt"), service.exportLogs())

    assertEquals(listOf("logs_2026-12-31T10-00-00.txt" to Log.export()), files.exported)
  }

  @Test
  fun `when the offline data is exported then the text goes out as it lies`() =
    runTest {
      listOf("""{"lists":[],"days":[],"thoughts":[]}""", "no journal at all \u00e9", "").forEach { text ->
        offlineData.onText = { text }

        assertEquals(ExportResult.Success("vibits_2026-12-31T10-00-00.json"), service.exportData())

        assertEquals("vibits_2026-12-31T10-00-00.json" to text, files.exported.last())
      }
    }

  @Test
  fun `when there is no offline data then an empty journal goes out`() =
    runTest {
      service.exportData()

      assertEquals(listOf("""{"lists":[],"days":[],"thoughts":[]}"""), files.exported.map { it.second })
    }

  @Test
  fun `when the offline data does not open then nothing goes out and the log has no word of it`() =
    runTest {
      Log.clear()
      offlineData.onText = { error("quoted diary") }

      assertEquals(ExportResult.Failure, service.exportData())

      assertEquals(emptyList(), files.exported)
      assertFalse("diary" in Log.export(), Log.export())
    }

  @Test
  fun `when the text holds half a character then no file looks like a copy of it`() =
    runTest {
      offlineData.onText = { "cut \uD83D" }

      assertEquals(ExportResult.Failure, service.exportData())

      assertEquals(emptyList(), files.exported)
    }

  @Test
  fun `when no file can be written then the export has failed`() =
    runTest {
      files.isFailing = true

      assertEquals(ExportResult.Failure, service.exportLogs())
      assertEquals(ExportResult.Failure, service.exportData())
    }

  @Test
  fun `when the export is cancelled then that is no failure`() =
    runTest {
      offlineData.onText = { throw CancellationException("Closed") }

      assertFailsWith<CancellationException> { service.exportData() }
    }
}
