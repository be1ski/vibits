package space.be1ski.vibits.feature.settings.domain.model

sealed interface ExportResult {
  data class Success(
    val filePath: String,
  ) : ExportResult

  data object Failure : ExportResult
}
