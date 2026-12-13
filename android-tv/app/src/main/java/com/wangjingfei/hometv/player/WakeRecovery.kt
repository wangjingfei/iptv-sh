package com.wangjingfei.hometv.player

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal class WakeRecovery {
    private var stoppedAt: Long? = null
    private var retriedFrame = false

    fun stopped(now: Long) { stoppedAt = now }

    fun needsRebuild(now: Long): Boolean {
        val start = stoppedAt ?: return false
        stoppedAt = null
        return now - start >= 60_000L
    }

    fun resetFrameBudget() { retriedFrame = false }

    fun takeFrameRetry(): Boolean {
        if (retriedFrame) return false
        retriedFrame = true
        return true
    }

    // Only probe the configured media endpoint. A LAN without Internet is sufficient.
    suspend fun awaitEndpoint(url: String, probe: suspend (String, Int) -> Boolean = ::connect): Boolean {
        val endpoint = runCatching { URL(url) }.getOrNull() ?: return false
        if (endpoint.protocol !in setOf("http", "https") || endpoint.host.isBlank()) return false
        val port = if (endpoint.port == -1) endpoint.defaultPort else endpoint.port
        if (port !in 1..65535) return false
        var waited = false
        while (!probe(endpoint.host, port)) {
            waited = true
            delay(3_000)
        }
        return waited
    }
}

private suspend fun connect(host: String, port: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        Socket().use { it.connect(InetSocketAddress(host, port), 1_500) }
        true
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
