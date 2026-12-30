package space.be1ski.vibits.core.platform.network

import io.ktor.client.engine.HttpClientEngineFactory

internal expect fun httpClientEngine(): HttpClientEngineFactory<*>
