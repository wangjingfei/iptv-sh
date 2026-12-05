package com.wangjingfei.hometv.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlaybackErrorPolicyTest {
    @Test
    fun retriesTransientNetworkAndServerFailures() {
        val network = PlaybackErrorPolicy.classify("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED", null, "断开")
        val server = PlaybackErrorPolicy.classify("ERROR_CODE_IO_BAD_HTTP_STATUS", 503, null)

        assertThat(network.retryDelaysMillis).containsExactly(1_000L, 2_000L, 4_000L).inOrder()
        assertThat(network.conclusion).isEqualTo("电视无法连接直播服务")
        assertThat(server.retryDelaysMillis).hasSize(3)
        assertThat(server.conclusion).contains("NAS")
    }

    @Test
    fun doesNotLoopForMissingChannelOrExhaustedDecoderFallback() {
        val missing = PlaybackErrorPolicy.classify("ERROR_CODE_IO_BAD_HTTP_STATUS", 404, null)
        val decoder = PlaybackErrorPolicy.classify("ERROR_CODE_DECODING_FAILED", null, "unsupported")

        assertThat(missing.retryDelaysMillis).isEmpty()
        assertThat(missing.conclusion).isEqualTo("频道配置已失效")
        assertThat(decoder.retryDelaysMillis).isEmpty()
        assertThat(decoder.conclusion).contains("回退")
    }

    @Test
    fun firstFrameTimeoutDoesNotGuessOneRootCauseOrRetryForever() {
        val timeout = PlaybackErrorPolicy.firstFrameTimeout()

        assertThat(timeout.conclusion).isEqualTo("频道长时间没有画面")
        assertThat(timeout.detail).contains("电视不支持")
        assertThat(timeout.detail).contains("直播流不完整")
        assertThat(timeout.retryDelaysMillis).isEmpty()

        val withSnapshot = PlaybackErrorPolicy.firstFrameTimeout("state=BUFFERING, video=none")
        assertThat(withSnapshot.detail).contains("[state=BUFFERING, video=none]")
    }

    @Test
    fun detectsHlsPlaylistUrls() {
        assertThat(PlayerManager.isHlsUrl("http://192.168.31.200:8090/cctv1/index.m3u8")).isTrue()
        assertThat(PlayerManager.isHlsUrl("http://192.168.31.200:8090/cctv1/index.M3U8?v=1")).isTrue()
        assertThat(PlayerManager.isHlsUrl("http://192.168.31.200:8090/cctv1/stream.mp4")).isFalse()
    }
}
