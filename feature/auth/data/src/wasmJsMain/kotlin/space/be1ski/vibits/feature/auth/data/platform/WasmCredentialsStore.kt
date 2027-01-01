package space.be1ski.vibits.feature.auth.data.platform

import kotlinx.browser.localStorage
import space.be1ski.vibits.feature.auth.data.internal.CredentialsStoreImpl
import space.be1ski.vibits.feature.auth.data.internal.StoredValue

private const val KEY_CONNECTION = "vibits.connection"

private class WasmConnectionValue : StoredValue {
  override fun read(): String? = localStorage.getItem(KEY_CONNECTION)

  override fun write(value: String?) {
    if (value == null) localStorage.removeItem(KEY_CONNECTION) else localStorage.setItem(KEY_CONNECTION, value)
  }
}

actual fun createCredentialsStore(): CredentialsStore = CredentialsStoreImpl(WasmConnectionValue())
