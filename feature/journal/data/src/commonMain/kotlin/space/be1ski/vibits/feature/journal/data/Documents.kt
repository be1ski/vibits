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

/** Under another name the app would not find what it has written before. */
internal val DocumentName.storedName: String
  get() =
    when (this) {
      DocumentName.HABITS -> "habits"
      DocumentName.THOUGHTS -> "thoughts"
      DocumentName.QUEUE -> "queue"
      DocumentName.OFFLINE -> "offline"
    }

class MemoryDocuments internal constructor(
  private val texts: MutableMap<DocumentName, String>,
) : Documents {
  constructor() : this(mutableMapOf())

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
