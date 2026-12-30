package space.be1ski.vibits.core.platform.network

import java.net.UnknownServiceException

// The answer of Android for the same engine, tested here. In the app it is always false: OkHttp permits http on the desktop.
actual fun Throwable.isCleartextRefused(): Boolean =
  this is UnknownServiceException && message.orEmpty().startsWith("CLEARTEXT communication")
