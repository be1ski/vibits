package space.be1ski.vibits.feature.journal.data

/** The texts the app keeps. One is written whole or not at all. */
interface Documents {
  /** Null when there is none. Throws when it cannot be read. */
  suspend fun read(name: DocumentName): String?

  suspend fun write(
    name: DocumentName,
    text: String,
  )

  /** That there is none is no failure. */
  suspend fun delete(name: DocumentName)
}

enum class DocumentName { HABITS, THOUGHTS, QUEUE, OFFLINE }

class MemoryDocuments : Documents {
  private val texts = mutableMapOf<DocumentName, String>()

  override suspend fun read(name: DocumentName): String? = texts[name]

  override suspend fun write(
    name: DocumentName,
    text: String,
  ) {
    texts[name] = text
  }

  override suspend fun delete(name: DocumentName) {
    texts.remove(name)
  }
}
