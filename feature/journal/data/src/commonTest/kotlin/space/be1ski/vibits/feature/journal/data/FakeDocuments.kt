package space.be1ski.vibits.feature.journal.data

/**
 * In memory. [beforeChange] gets the number of each write and deletion, from 1, and its name; what it throws is the failure,
 * and the text stays. A crash is one that throws from some number on, and a new instance over the same [texts].
 */
class FakeDocuments(
  val texts: MutableMap<DocumentName, String> = mutableMapOf(),
) : Documents {
  var beforeRead: suspend (DocumentName) -> Unit = {}
  var beforeChange: suspend (number: Int, name: DocumentName) -> Unit = { _, _ -> }
  var changes = 0
    private set

  override suspend fun read(name: DocumentName): String? {
    beforeRead(name)
    return texts[name]
  }

  override suspend fun write(
    name: DocumentName,
    text: String,
  ) {
    beforeChange(++changes, name)
    texts[name] = text
  }

  override suspend fun delete(name: DocumentName) {
    beforeChange(++changes, name)
    texts.remove(name)
  }
}
