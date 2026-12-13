package com.wangjingfei.hometv.player

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeRecoveryTest {
    @Test fun standbyIncludesSleepAndIsConsumedOnlyOnce() {
        val recovery = WakeRecovery()
        assertFalse(recovery.needsRebuild(100_000))
        for (duration in listOf(59_999L, 60_000L, 86_400_000L)) {
            recovery.stopped(100_000)
            assertEquals(duration >= 60_000, recovery.needsRebuild(100_000 + duration))
            assertFalse(recovery.needsRebuild(100_001 + duration))
        }
    }

    @Test fun firstFrameRetryIsBoundedPerAttempt() {
        val recovery = WakeRecovery()
        repeat(3) {
            assertTrue(recovery.takeFrameRetry())
            assertFalse(recovery.takeFrameRetry())
            recovery.resetFrameBudget()
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun reconnectAfterOrdinaryRetriesWouldBeExhausted() = runTest {
        var probes = 0
        val recovery = WakeRecovery()
        assertTrue(recovery.awaitEndpoint("http://nas:8090/a/index.m3u8") { host, port ->
            assertEquals("nas", host)
            assertEquals(8090, port)
            ++probes == 12
        })
        assertEquals(33_000L, testScheduler.currentTime)
        assertFalse(recovery.awaitEndpoint("https://nas/live") { _, port -> port == 443 })
        assertFalse(recovery.awaitEndpoint("bad") { _, _ -> error("invalid endpoint") })
    }

    @Test fun leavingPlayerCancelsOfflineWait() = runTest {
        var probes = 0
        val job = launch {
            WakeRecovery().awaitEndpoint("http://nas/live") { _, _ -> probes++; false }
            error("cancelled channel must not restart")
        }
        yield()
        job.cancelAndJoin()
        assertEquals(1, probes)
    }
}
