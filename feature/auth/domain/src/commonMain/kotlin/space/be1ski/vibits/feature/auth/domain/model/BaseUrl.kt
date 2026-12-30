package space.be1ski.vibits.feature.auth.domain.model

fun String.normalizeBaseUrl(): String = trim().trimEnd('/')
