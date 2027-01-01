package space.be1ski.vibits.core.platform.test

import space.be1ski.vibits.core.platform.export.FileExporter

/** Keeps what it is given and answers with the name of the file, as where the user picks the place. */
class FakeFileExporter : FileExporter {
  var isFailing = false
  val exported = mutableListOf<Pair<String, String>>()

  override fun export(
    fileName: String,
    content: String,
  ): String? {
    if (isFailing) return null
    exported += fileName to content
    return fileName
  }
}
