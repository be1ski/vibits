package space.be1ski.vibits.core.platform.network

import io.ktor.client.engine.darwin.DarwinHttpRequestException
import platform.Foundation.NSURLErrorAppTransportSecurityRequiresSecureConnection
import platform.Foundation.NSURLErrorDomain

actual fun Throwable.isCleartextRefused(): Boolean {
  val error = (this as? DarwinHttpRequestException)?.origin ?: return false
  return error.domain == NSURLErrorDomain && error.code == NSURLErrorAppTransportSecurityRequiresSecureConnection
}
