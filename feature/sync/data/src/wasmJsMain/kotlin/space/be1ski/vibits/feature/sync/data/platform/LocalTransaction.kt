package space.be1ski.vibits.feature.sync.data.platform

actual fun createLocalTransaction(): LocalTransaction = WasmLocalTransaction()

private class WasmLocalTransaction : LocalTransaction {
  override suspend fun <R> invoke(block: suspend () -> R): R = block()
}
