package space.be1ski.vibits.core.platform.network

// The browser blocks http on an https page as well, but the failure does not tell why.
actual fun Throwable.isCleartextRefused(): Boolean = false
