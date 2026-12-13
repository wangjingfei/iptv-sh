@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.wangjingfei.hometv.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import com.wangjingfei.hometv.data.Channel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class PlayerManager @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val dataSourceFactory = DefaultHttpDataSource.Factory()
        .setConnectTimeoutMs(5_000)
        .setReadTimeoutMs(15_000)
        .setAllowCrossProtocolRedirects(false)
    private val hlsMediaSourceFactory = HlsMediaSource.Factory(dataSourceFactory)
        .setAllowChunklessPreparation(false)
    var player by mutableStateOf(createPlayer())
        private set

    private fun createPlayer(): ExoPlayer = ExoPlayer.Builder(context)
        .setRenderersFactory(DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(dataSourceFactory))
        .build()
        .apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            repeatMode = Player.REPEAT_MODE_OFF
            playWhenReady = true
        }
    private val sessionId = java.util.UUID.randomUUID().toString()
    private var mediaSession = MediaSession.Builder(context, player).setId(sessionId).build()
    private val _currentChannel = MutableStateFlow<Channel?>(null)
    val currentChannel: StateFlow<Channel?> = _currentChannel

    init {
        installLiveSeek()
    }

    fun rebuild(listener: Player.Listener) {
        val parameters = player.trackSelectionParameters
        player.removeListener(listener)
        release()
        player = createPlayer().apply { trackSelectionParameters = parameters }
        mediaSession = MediaSession.Builder(context, player).setId(sessionId).build()
        installLiveSeek()
        player.addListener(listener)
    }

    private fun installLiveSeek() {
        player.addListener(
            object : Player.Listener {
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (
                        playWhenReady &&
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST &&
                        player.isCurrentMediaItemLive &&
                        player.playbackState != Player.STATE_IDLE &&
                        player.playbackState != Player.STATE_ENDED
                    ) {
                        player.seekToDefaultPosition()
                    }
                }
            },
        )
    }

    internal fun canReuseChannel(channel: Channel): Boolean =
        _currentChannel.value?.id == channel.id &&
            player.mediaItemCount > 0 &&
            player.playbackState != Player.STATE_IDLE &&
            player.playbackState != Player.STATE_ENDED

    fun play(channel: Channel) {
        if (canReuseChannel(channel)) {
            player.play()
            return
        }
        loadChannelAtLiveEdge(channel)
    }

    fun reload(channel: Channel) = loadChannelAtLiveEdge(channel)

    fun pause() = player.pause()

    fun resumeAtLiveEdge() {
        val channel = _currentChannel.value
        if (channel != null && (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED)) {
            loadChannelAtLiveEdge(channel)
            return
        }
        player.seekToDefaultPosition()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    private fun loadChannelAtLiveEdge(channel: Channel) {
        _currentChannel.value = channel
        val mediaItem = MediaItem.Builder()
            .setMediaId(channel.id)
            .setUri(channel.streamUrl)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(channel.name).build())
            .build()
        player.stop()
        player.clearMediaItems()
        if (isHlsUrl(channel.streamUrl)) {
            player.setMediaSource(hlsMediaSourceFactory.createMediaSource(mediaItem), /* resetPosition = */ true)
        } else {
            player.setMediaItem(mediaItem, /* resetPosition = */ true)
        }
        player.prepare()
        player.play()
    }

    fun diagnosticSnapshot(): String {
        val stateName = when (player.playbackState) {
            Player.STATE_IDLE -> "IDLE"
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"
            Player.STATE_ENDED -> "ENDED"
            else -> player.playbackState.toString()
        }
        val suppression = when (player.playbackSuppressionReason) {
            Player.PLAYBACK_SUPPRESSION_REASON_NONE -> "NONE"
            Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS -> "AUDIO_FOCUS_LOSS"
            Player.PLAYBACK_SUPPRESSION_REASON_UNSUITABLE_AUDIO_OUTPUT -> "UNSUITABLE_AUDIO"
            else -> player.playbackSuppressionReason.toString()
        }
        val videoFormat = player.videoFormat
        val audioFormat = player.audioFormat
        val videoText = videoFormat?.let { "${it.sampleMimeType ?: "?"} ${it.width}x${it.height}" } ?: "none"
        val audioText = audioFormat?.let { "${it.sampleMimeType ?: "?"} ${it.channelCount}ch" } ?: "none"
        val size = player.videoSize
        val liveOffset = player.currentLiveOffset.takeIf { it != C.TIME_UNSET }?.let { "${it}ms" } ?: "n/a"
        return "state=$stateName, pwr=${player.playWhenReady}, playing=${player.isPlaying}, " +
            "suppress=$suppression, live=${player.isCurrentMediaItemLive}, " +
            "pos=${player.currentPosition}ms, buf=${player.bufferedPosition}ms, offset=$liveOffset, " +
            "video=$videoText, audio=$audioText, size=${size.width}x${size.height}"
    }

    data class AudioCycleResult(val language: String?, val trackCount: Int, val changed: Boolean)

    fun cycleAudioLanguage(): AudioCycleResult {
        val languages = player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_AUDIO }
            .flatMap { group -> (0 until group.mediaTrackGroup.length).mapNotNull { group.mediaTrackGroup.getFormat(it).language } }
            .distinct()
        if (languages.isEmpty()) return AudioCycleResult(language = null, trackCount = 0, changed = false)
        if (languages.size == 1) {
            val only = languages.first()
            val current = player.trackSelectionParameters.preferredAudioLanguages.firstOrNull()
            return AudioCycleResult(language = current ?: only, trackCount = 1, changed = false)
        }
        val current = player.trackSelectionParameters.preferredAudioLanguages.firstOrNull()
        val next = languages[(languages.indexOf(current).takeIf { it >= 0 }?.plus(1) ?: 0) % languages.size]
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguage(next)
            .build()
        return AudioCycleResult(language = next, trackCount = languages.size, changed = next != current)
    }

    fun setSubtitlesEnabled(enabled: Boolean): Boolean {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
            .build()
        return enabled
    }

    fun setPreferredAudioLanguage(language: String?) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguage(language)
            .build()
    }

    fun stop() = player.stop()

    fun release() {
        mediaSession.release()
        player.release()
    }

    internal companion object {
        fun isHlsUrl(url: String): Boolean =
            runCatching { URI(url).path.orEmpty().lowercase().endsWith(".m3u8") }.getOrDefault(false)
    }
}
