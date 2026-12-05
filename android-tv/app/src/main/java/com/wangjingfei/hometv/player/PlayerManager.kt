@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.wangjingfei.hometv.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.session.MediaSession
import com.wangjingfei.hometv.data.Channel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@Singleton
class PlayerManager @Inject constructor(@ApplicationContext context: Context) {
    private val dataSourceFactory = DefaultHttpDataSource.Factory()
        .setConnectTimeoutMs(5_000)
        .setReadTimeoutMs(15_000)
        .setAllowCrossProtocolRedirects(false)
    val player: ExoPlayer = ExoPlayer.Builder(context)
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
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
        }
    private val mediaSession = MediaSession.Builder(context, player).build()
    private val _currentChannel = MutableStateFlow<Channel?>(null)
    val currentChannel: StateFlow<Channel?> = _currentChannel

    init {
        player.addListener(
            object : Player.Listener {
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (
                        playWhenReady &&
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST &&
                        player.isCurrentMediaItemLive
                    ) {
                        player.seekToDefaultPosition()
                    }
                }
            },
        )
    }

    fun play(channel: Channel) {
        if (_currentChannel.value?.id == channel.id && player.mediaItemCount > 0) {
            if (player.playbackState == Player.STATE_IDLE) restartAtLiveEdge() else player.play()
            return
        }
        _currentChannel.value = channel
        player.setMediaItem(
            MediaItem.Builder()
                .setMediaId(channel.id)
                .setUri(channel.streamUrl)
                .setMediaMetadata(androidx.media3.common.MediaMetadata.Builder().setTitle(channel.name).build())
                .build(),
        )
        player.prepare()
        player.play()
    }

    fun retry() = restartAtLiveEdge()

    fun pause() = player.pause()

    fun resumeAtLiveEdge() {
        player.seekToDefaultPosition()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    private fun restartAtLiveEdge() {
        player.seekToDefaultPosition()
        player.prepare()
        player.play()
    }

    fun togglePlayback() {
        if (player.playWhenReady) pause() else resumeAtLiveEdge()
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
}
