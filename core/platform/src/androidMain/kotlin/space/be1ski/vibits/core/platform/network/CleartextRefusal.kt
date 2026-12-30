package space.be1ski.vibits.core.platform.network

import java.net.UnknownServiceException

// OkHttp throws the same type when an https connection finds no common protocol: only the message tells them apart.
actual fun Throwable.isCleartextRefused(): Boolean =
  this is UnknownServiceException && message.orEmpty().startsWith("CLEARTEXT communication")
