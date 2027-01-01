package space.be1ski.vibits.core.platform.test

import space.be1ski.vibits.core.platform.storage.OldOfflineData

class FakeOldOfflineData : OldOfflineData {
  var look: suspend () -> Boolean? = { false }
  var read: suspend () -> String = { error("There is no old data") }

  override suspend fun isThere(): Boolean? = look()

  override suspend fun text(): String = read()
}
