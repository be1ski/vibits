package space.be1ski.vibits.feature.journal.domain.test

import space.be1ski.vibits.feature.journal.domain.OfflineData

/** What the two functions throw is the failure. */
class FakeOfflineData(
  var onText: () -> String? = { null },
  var onDelete: () -> Unit = {},
) : OfflineData {
  var deletions = 0
    private set

  override suspend fun text(): String? = onText()

  override suspend fun delete() {
    onDelete()
    deletions++
  }
}
