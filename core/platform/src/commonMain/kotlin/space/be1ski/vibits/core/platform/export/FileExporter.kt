package space.be1ski.vibits.core.platform.export

/**
 * Platform-specific file exporter: saves the file to a folder of the user or offers it in the system share sheet.
 */
interface FileExporter {
  /**
   * Export text content to a file. Call it on the main thread.
   * @param fileName The name of the file (e.g., "logs.txt", "vibits.json")
   * @param content The content to write
   * @return The file path, or the file name where the user picks the destination; null on failure
   */
  fun export(
    fileName: String,
    content: String,
  ): String?
}

expect fun createFileExporter(): FileExporter
