package space.be1ski.vibits.core.platform.network

import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.js.Js

internal actual fun httpClientEngine(): HttpClientEngineFactory<*> = Js
