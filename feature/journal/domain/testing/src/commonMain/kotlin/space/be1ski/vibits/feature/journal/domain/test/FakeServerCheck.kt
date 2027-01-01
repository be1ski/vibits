package space.be1ski.vibits.feature.journal.domain.test

import space.be1ski.vibits.feature.journal.domain.Checked
import space.be1ski.vibits.feature.journal.domain.ServerCheck

class FakeServerCheck(
  var result: Checked = Checked.NoServer,
) : ServerCheck {
  /** Address and key of each call. */
  val asked = mutableListOf<Pair<String, String>>()

  override suspend fun check(
    address: String,
    key: String,
  ): Checked {
    asked += address to key
    return result
  }
}
