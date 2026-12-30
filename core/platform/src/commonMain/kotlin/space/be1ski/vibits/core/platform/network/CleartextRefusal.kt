package space.be1ski.vibits.core.platform.network

/** Whether a request failed because the platform does not allow plain http. */
expect fun Throwable.isCleartextRefused(): Boolean
