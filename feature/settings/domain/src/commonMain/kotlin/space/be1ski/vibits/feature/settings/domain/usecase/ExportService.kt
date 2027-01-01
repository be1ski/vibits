package space.be1ski.vibits.feature.settings.domain.usecase

import dev.zacsweers.metro.Inject
import kotlinx.serialization.json.Json
import space.be1ski.vibits.core.platform.export.FileExporter
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.OfflineData
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.settings.domain.model.ExportResult
import kotlin.time.Clock

private const val TAG = "ExportService"
private const val TIMESTAMP_LENGTH = 19

@Inject
class ExportService(
  private val fileExporter: FileExporter,
  private val offlineData: OfflineData,
  private val clock: Clock,
) {
  fun exportLogs(): ExportResult = export("logs", "txt", Log.export())

  /** The text goes out as it lies: one that no longer reads as a journal can be rescued so. */
  suspend fun exportData(): ExportResult =
    runSuspendCatching {
      val text = offlineData.text() ?: Json.encodeToString(Journal.serializer(), emptyJournal)
      // The file would hold another character in the place of half a one, and look like a copy
      text.encodeToByteArray(throwOnInvalidSequence = true).decodeToString()
    }.onFailure { Log.e(TAG, "Failed to read the offline data for an export", it) }
      .fold(onSuccess = { export("vibits", "json", it) }, onFailure = { ExportResult.Failure })

  private fun export(
    prefix: String,
    extension: String,
    content: String,
  ): ExportResult {
    val time =
      clock
        .now()
        .toString()
        .replace(":", "-")
        .replace(".", "-")
        .take(TIMESTAMP_LENGTH)
    return fileExporter.export("${prefix}_$time.$extension", content)?.let(ExportResult::Success) ?: ExportResult.Failure
  }
}
