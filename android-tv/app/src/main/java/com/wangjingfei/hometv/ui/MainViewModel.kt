package com.wangjingfei.hometv.ui

import android.content.Intent
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import com.wangjingfei.hometv.BuildConfig
import com.wangjingfei.hometv.data.Channel
import com.wangjingfei.hometv.data.DiagnosticItem
import com.wangjingfei.hometv.data.DiagnosticStatus
import com.wangjingfei.hometv.data.IptvRepository
import com.wangjingfei.hometv.data.NetworkMonitor
import com.wangjingfei.hometv.data.Programme
import com.wangjingfei.hometv.data.SettingsRepository
import com.wangjingfei.hometv.data.SourceConfig
import com.wangjingfei.hometv.data.SourceProbe
import com.wangjingfei.hometv.data.networkOrigin
import com.wangjingfei.hometv.player.PlayerManager
import com.wangjingfei.hometv.player.PlaybackErrorPolicy
import com.wangjingfei.hometv.player.PlaybackFailure
import com.wangjingfei.hometv.player.WakeRecovery
import com.wangjingfei.hometv.remote.RemoteSetupCoordinator
import com.wangjingfei.hometv.remote.RemoteSetupPhase
import com.wangjingfei.hometv.remote.RemoteSetupSession
import com.wangjingfei.hometv.remote.RemoteSourceSubmission
import com.wangjingfei.hometv.update.AppUpdateManager
import com.wangjingfei.hometv.update.UpdateState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel as CoroutineChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

enum class AppScreen { SETUP, HOME, PLAYER, SETTINGS }
enum class FirstFrameWait { WAITING_FOR_SERVER, STARTING, CONNECTING, SLOW }

data class SourceDraft(val playlistUrl: String, val epgUrl: String)

internal object GuideRefreshPolicy {
    const val REFRESH_INTERVAL_MS = 6 * 60 * 60_000L
    const val EPG_STALE_INTERVAL_MS = 12 * 60 * 60_000L
    val RETRY_DELAYS_MS = listOf(60_000L, 5 * 60_000L, 15 * 60_000L, 30 * 60_000L)

    fun needsBackgroundSync(
        nowMillis: Long,
        lastSyncAt: Long,
        lastEpgSyncAt: Long,
        hasChannels: Boolean,
        hasEpgSource: Boolean,
    ): Boolean {
        if (!hasChannels) return true
        if (lastSyncAt <= 0L || nowMillis - lastSyncAt >= REFRESH_INTERVAL_MS) return true
        if (hasEpgSource && (lastEpgSyncAt <= 0L || nowMillis - lastEpgSyncAt >= EPG_STALE_INTERVAL_MS)) return true
        return false
    }

    fun nextCheckDelayMillis(
        nowMillis: Long,
        lastSyncAt: Long,
        lastEpgSyncAt: Long,
        hasEpgSource: Boolean,
    ): Long {
        val nextRefreshIn = (REFRESH_INTERVAL_MS - (nowMillis - lastSyncAt))
            .coerceIn(RETRY_DELAYS_MS.first(), REFRESH_INTERVAL_MS)
        val nextEpgStaleIn = if (hasEpgSource && lastEpgSyncAt > 0L) {
            (EPG_STALE_INTERVAL_MS - (nowMillis - lastEpgSyncAt))
                .coerceIn(RETRY_DELAYS_MS.first(), EPG_STALE_INTERVAL_MS)
        } else {
            REFRESH_INTERVAL_MS
        }
        return minOf(nextRefreshIn, nextEpgStaleIn)
    }

    fun retryDelayMillis(consecutiveFailures: Int): Long {
        if (consecutiveFailures <= 0) return REFRESH_INTERVAL_MS
        val index = (consecutiveFailures - 1).coerceAtMost(RETRY_DELAYS_MS.lastIndex)
        return RETRY_DELAYS_MS[index]
    }
}

data class MainUiState(
    val screen: AppScreen = AppScreen.SETUP,
    val channels: List<Channel> = emptyList(),
    val programmes: List<Programme> = emptyList(),
    val config: SourceConfig = SourceConfig(BuildConfig.DEFAULT_PLAYLIST_URL, BuildConfig.DEFAULT_PLAYLIST_URL.substringBeforeLast('/') + "/epg.xml", false),
    val selectedGroup: String = "全部",
    val searchQuery: String = "",
    val isSyncing: Boolean = false,
    val message: String? = null,
    val selectedChannel: Channel? = null,
    val pendingSwitchChannel: Channel? = null,
    val firstFrameWait: FirstFrameWait? = null,
    val playbackGroup: String = "全部",
    val playbackChannelIds: List<String> = emptyList(),
    val playerNotice: String? = null,
    val controlsVisible: Boolean = true,
    val numericBuffer: String = "",
    val playbackState: Int = Player.STATE_IDLE,
    val playWhenReady: Boolean = true,
    val isPlaying: Boolean = false,
    val playbackError: String? = null,
    val diagnostics: List<DiagnosticItem> = emptyList(),
    val audioLabel: String? = null,
    val subtitlesEnabled: Boolean = true,
    val lastChannelId: String? = null,
    val homeFocusChannelId: String? = null,
    val homeFocusRequestVersion: Long = 0L,
    val lastEpgSyncAt: Long = 0L,
    val showBuffering: Boolean = false,
    val lastPlaybackFailure: PlaybackFailure? = null,
    val lastPlaybackFailureAt: Long = 0L,
    val lastSyncWarning: String? = null,
    val isTestingSources: Boolean = false,
    val testedSource: SourceProbe? = null,
    val sourceDraft: SourceDraft? = null,
    val sourceDraftVersion: Long = 0L,
    val remoteSetup: RemoteSetupSession? = null,
    val updateState: UpdateState = UpdateState.Idle,
) {
    val shouldKeepScreenOn: Boolean get() = isPlaying
    val isPlaybackActive: Boolean get() = playWhenReady && playbackError == null
    val shouldAutoHideControls: Boolean get() = playbackError == null && playWhenReady
    val showPlaybackRetry: Boolean get() = playbackError != null || firstFrameWait == FirstFrameWait.SLOW ||
        firstFrameWait == FirstFrameWait.WAITING_FOR_SERVER
    val groups: List<String> get() = (listOf("全部", "收藏", "最近") + channels.map { it.group }).distinct()
    val visibleChannels: List<Channel> get() {
        val grouped = when (selectedGroup) {
            "收藏" -> channels.filter { it.favorite }
            "最近" -> channels.filter { it.lastWatchedAt != null }.sortedByDescending { it.lastWatchedAt }
            "全部" -> channels
            else -> channels.filter { it.group == selectedGroup }
        }
        return if (searchQuery.isBlank()) grouped else grouped.filter { it.name.contains(searchQuery, ignoreCase = true) || it.number.toString() == searchQuery }
    }

    fun playbackChannels(): List<Channel> {
        if (playbackChannelIds.isEmpty() || playbackGroup == "全部") return channels
        val byId = channels.associateBy { it.id }
        val scoped = playbackChannelIds.mapNotNull { byId[it] }
        return if (scoped.size > 1) scoped else channels
    }

    fun currentProgramme(channelId: String, now: Long = System.currentTimeMillis()): Programme? =
        programmes.firstOrNull { it.channelId == channelId && it.startAt <= now && (it.stopAt == null || it.stopAt > now) }

    fun nextProgramme(channelId: String, now: Long = System.currentTimeMillis()): Programme? =
        programmes.firstOrNull { it.channelId == channelId && it.startAt > now }
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: IptvRepository,
    private val settings: SettingsRepository,
    val playerManager: PlayerManager,
    private val networkMonitor: NetworkMonitor,
    private val remoteSetupCoordinator: RemoteSetupCoordinator,
    private val appUpdateManager: AppUpdateManager,
    private val savedState: SavedStateHandle,
) : ViewModel(), Player.Listener {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()
    private val externalActionChannel = CoroutineChannel<Intent>(CoroutineChannel.BUFFERED)
    val externalActions = externalActionChannel.receiveAsFlow()
    private var controlsJob: Job? = null
    private var numericJob: Job? = null
    private var switchJob: Job? = null
    private var retryJob: Job? = null
    private var bufferingJob: Job? = null
    private var firstFrameJob: Job? = null
    private var playerNoticeJob: Job? = null
    private var remoteSetupExpiryJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var firstFrameChannelId: String? = null
    private var pendingPlaybackChannel: Channel? = null
    private val syncMutex = Mutex()
    private var retryCount = 0
    private val recovery = WakeRecovery()
    private var restoreId = savedState.get<String>(PLAYING_ID)
    private var foreground = false
    private var restoring = false
    private var paused = false
    @Volatile
    var isSearchFocused: Boolean = false
        private set

    fun setSearchFocused(focused: Boolean) {
        isSearchFocused = focused
    }

    init {
        playerManager.player.addListener(this)
        viewModelScope.launch {
            settings.config.collect { config ->
                val current = _uiState.value
                _uiState.value = current.copy(
                    config = config,
                    screen = if (config.setupComplete && current.channels.isNotEmpty() && current.screen == AppScreen.SETUP) AppScreen.HOME else current.screen,
                )
                restoreTask()
            }
        }
        viewModelScope.launch {
            settings.lastChannelId.collect { _uiState.value = _uiState.value.copy(lastChannelId = it) }
        }
        viewModelScope.launch {
            settings.lastEpgSyncAt.collect { _uiState.value = _uiState.value.copy(lastEpgSyncAt = it) }
        }
        viewModelScope.launch {
            settings.subtitlesEnabled.collect {
                playerManager.setSubtitlesEnabled(it)
                _uiState.value = _uiState.value.copy(subtitlesEnabled = it)
            }
        }
        viewModelScope.launch {
            settings.audioLanguage.collect {
                playerManager.setPreferredAudioLanguage(it)
                _uiState.value = _uiState.value.copy(audioLabel = it)
            }
        }
        viewModelScope.launch {
            remoteSetupCoordinator.session.collect { session ->
                _uiState.value = _uiState.value.copy(remoteSetup = session)
            }
        }
        viewModelScope.launch {
            remoteSetupCoordinator.submissions.collect(::handleRemoteSubmission)
        }
        viewModelScope.launch {
            appUpdateManager.state.collect { updateState ->
                _uiState.value = _uiState.value.copy(updateState = updateState)
            }
        }
        viewModelScope.launch {
            repository.channels.collect { channels ->
                val current = _uiState.value
                _uiState.value = current.copy(
                    channels = channels,
                    screen = if (channels.isNotEmpty() && current.config.setupComplete && current.screen == AppScreen.SETUP) AppScreen.HOME else current.screen,
                )
                restoreTask()
            }
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            repository.programmes(now - 6 * 60 * 60_000L, now + 7 * 24 * 60 * 60_000L).collect {
                _uiState.value = _uiState.value.copy(programmes = it)
            }
        }
        viewModelScope.launch {
            delay(250)
            var consecutiveFailures = 0
            while (true) {
                val config = settings.config.first()
                if (!config.setupComplete) {
                    consecutiveFailures = 0
                    delay(GuideRefreshPolicy.RETRY_DELAYS_MS.first())
                    continue
                }
                val now = System.currentTimeMillis()
                val lastSyncAt = settings.lastSyncAt.first()
                val lastEpgSyncAt = settings.lastEpgSyncAt.first()
                val hasChannels = repository.channels.first().isNotEmpty()
                val hasEpgSource = config.epgUrl.isNotBlank()
                val needsSync = GuideRefreshPolicy.needsBackgroundSync(
                    nowMillis = now,
                    lastSyncAt = lastSyncAt,
                    lastEpgSyncAt = lastEpgSyncAt,
                    hasChannels = hasChannels,
                    hasEpgSource = hasEpgSource,
                )
                if (!needsSync) {
                    consecutiveFailures = 0
                    delay(
                        GuideRefreshPolicy.nextCheckDelayMillis(
                            nowMillis = now,
                            lastSyncAt = lastSyncAt,
                            lastEpgSyncAt = lastEpgSyncAt,
                            hasEpgSource = hasEpgSource,
                        ),
                    )
                    continue
                }
                when (syncSilently(config.playlistUrl, config.epgUrl)) {
                    true -> {
                        consecutiveFailures = 0
                        delay(GuideRefreshPolicy.REFRESH_INTERVAL_MS)
                    }
                    false -> {
                        consecutiveFailures += 1
                        delay(GuideRefreshPolicy.retryDelayMillis(consecutiveFailures))
                    }
                    null -> delay(GuideRefreshPolicy.RETRY_DELAYS_MS.first())
                }
            }
        }
        viewModelScope.launch {
            delay(2_000)
            appUpdateManager.check()
        }
    }

    fun checkForUpdate() {
        if (updateCheckJob?.isActive == true) return
        updateCheckJob = viewModelScope.launch { appUpdateManager.check(manual = true) }
    }

    fun downloadUpdate() {
        if (updateDownloadJob?.isActive == true) return
        updateDownloadJob = viewModelScope.launch {
            if (appUpdateManager.download()) requestUpdateInstall()
        }
    }

    fun dismissUpdatePrompt() = appUpdateManager.dismissPrompt()

    fun reportUpdateActionFailure() = appUpdateManager.reportExternalActionFailure()

    fun resumePendingUpdateInstall() {
        appUpdateManager.resumePendingInstall()?.let(externalActionChannel::trySend)
    }

    fun requestUpdateInstall() {
        if (appUpdateManager.requiresInstallPermission()) {
            appUpdateManager.markPermissionRequired()
            externalActionChannel.trySend(appUpdateManager.unknownSourcesIntent())
            return
        }
        appUpdateManager.markReadyAfterPermission()
        appUpdateManager.installerIntent()?.let(externalActionChannel::trySend)
    }

    fun testSources(playlistUrl: String, epgUrl: String) {
        if (_uiState.value.isTestingSources || _uiState.value.isSyncing) return
        viewModelScope.launch { probeSources(playlistUrl, epgUrl) }
    }

    fun applyTestedSource() {
        val probe = _uiState.value.testedSource ?: return
        stopRemoteSetup()
        sync(probe.playlistUrl, probe.resolvedEpgUrl)
    }

    fun startRemoteSetup(playlistUrl: String, epgUrl: String) {
        val result = remoteSetupCoordinator.start(playlistUrl, epgUrl)
        result.onSuccess { session ->
            remoteSetupExpiryJob?.cancel()
            remoteSetupExpiryJob = viewModelScope.launch {
                delay((session.expiresAt - System.currentTimeMillis()).coerceAtLeast(0L))
                if (_uiState.value.remoteSetup?.id == session.id) {
                    remoteSetupCoordinator.stop()
                    _uiState.value = _uiState.value.copy(message = "手机设置已过期，请重新打开二维码")
                }
            }
        }.onFailure { error ->
            _uiState.value = _uiState.value.copy(message = error.message ?: "无法启动手机设置")
        }
    }

    fun stopRemoteSetup() {
        remoteSetupExpiryJob?.cancel()
        remoteSetupExpiryJob = null
        remoteSetupCoordinator.stop()
    }

    fun invalidateSourceTest() {
        if (_uiState.value.testedSource != null) {
            _uiState.value = _uiState.value.copy(testedSource = null, message = null)
        }
    }

    fun sync(playlistUrl: String = _uiState.value.config.playlistUrl, epgUrl: String = _uiState.value.config.epgUrl) {
        if (_uiState.value.isSyncing) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSyncing = true, message = null)
            syncMutex.lock()
            try {
                runCatching { repository.sync(playlistUrl.trim(), epgUrl.trim()) }
                    .onSuccess {
                        val syncMessage = when {
                            it.playlistUpdated && it.epgUpdated -> "已同步 ${it.channelCount} 个频道、${it.programmeCount} 条节目"
                            it.playlistUpdated -> "已更新 ${it.channelCount} 个频道，节目单无变化"
                            it.epgUpdated -> "频道列表无变化，已更新 ${it.programmeCount} 条节目"
                            else -> "已检查 ${it.channelCount} 个频道，数据均为最新"
                        }
                        _uiState.value = _uiState.value.copy(
                            isSyncing = false,
                            screen = AppScreen.HOME,
                            message = it.warning ?: syncMessage,
                            lastSyncWarning = it.warning,
                        )
                    }
                    .onFailure {
                        val cached = _uiState.value.channels.isNotEmpty()
                        _uiState.value = _uiState.value.copy(
                            isSyncing = false,
                            screen = if (cached) _uiState.value.screen else AppScreen.SETUP,
                            message = it.message ?: "同步失败",
                        )
                    }
            } finally {
                syncMutex.unlock()
            }
        }
    }

    private suspend fun syncSilently(playlistUrl: String, epgUrl: String): Boolean? {
        if (_uiState.value.isSyncing || !syncMutex.tryLock()) return null
        return try {
            val result = runCatching { repository.sync(playlistUrl.trim(), epgUrl.trim()) }
            result.fold(
                onSuccess = {
                    _uiState.value = _uiState.value.copy(lastSyncWarning = it.warning)
                    !it.epgFailed
                },
                onFailure = { false },
            )
        } finally {
            syncMutex.unlock()
        }
    }

    fun openHome() {
        savedState.remove<String>(PLAYING_ID)
        stopRemoteSetup()
        playerNoticeJob?.cancel()
        if (_uiState.value.screen == AppScreen.PLAYER) {
            cancelPendingPlayback()
            playerManager.stop()
        }
        _uiState.value = _uiState.value.copy(screen = AppScreen.HOME, controlsVisible = false, playerNotice = null)
    }
    fun openSettings() { _uiState.value = _uiState.value.copy(screen = AppScreen.SETTINGS) }
    private val groupPositions = mutableMapOf<String, String>()

    fun rememberChannel(channelId: String) {
        groupPositions[_uiState.value.selectedGroup] = channelId
    }

    fun selectGroup(group: String) {
        val state = _uiState.value
        if (state.selectedGroup == group) return
        _uiState.value = state.copy(selectedGroup = group, homeFocusChannelId = groupPositions[group])
    }
    fun setSearch(query: String) { _uiState.value = _uiState.value.copy(searchQuery = query) }

    fun play(channel: Channel, preservePlaybackGroup: Boolean = false) {
        savedState[PLAYING_ID] = channel.id
        paused = false
        recovery.resetFrameBudget()
        stopRemoteSetup()
        cancelPendingSwitch()
        retryJob?.cancel()
        retryCount = 0
        val current = _uiState.value
        val (nextGroup, nextIds) = when {
            preservePlaybackGroup && current.playbackChannelIds.contains(channel.id) ->
                current.playbackGroup to current.playbackChannelIds
            current.screen == AppScreen.HOME && current.selectedGroup != "全部" -> {
                val visible = current.visibleChannels
                if (visible.size > 1 && visible.any { it.id == channel.id }) {
                    current.selectedGroup to visible.map { it.id }
                } else {
                    "全部" to emptyList()
                }
            }
            else -> "全部" to emptyList()
        }
        val alreadyInPlayer = current.screen == AppScreen.PLAYER
        pendingPlaybackChannel = if (alreadyInPlayer) null else channel
        viewModelScope.launch { repository.markWatched(channel.id) }
        _uiState.value = current.copy(
            screen = AppScreen.PLAYER,
            selectedChannel = channel,
            playbackGroup = nextGroup,
            playbackChannelIds = nextIds,
            homeFocusChannelId = channel.id,
            controlsVisible = true,
            playbackError = null,
            playerNotice = null,
        )
        if (alreadyInPlayer) startPlayback(channel)
        scheduleControlsHide()
    }

    fun onPlayerViewAttached(channel: Channel) {
        val pending = pendingPlaybackChannel
        if (pending != null && pending.id == channel.id && _uiState.value.screen == AppScreen.PLAYER) {
            pendingPlaybackChannel = null
            if (restoring) recoverChannel(pending) else startPlayback(pending)
            restoring = false
        }
    }

    fun switchChannel(delta: Int) {
        val state = _uiState.value
        if (state.screen != AppScreen.PLAYER) return
        val channels = state.playbackChannels()
        if (channels.isEmpty()) return
        val from = state.pendingSwitchChannel ?: state.selectedChannel
        val index = channels.indexOfFirst { it.id == from?.id }.coerceAtLeast(0)
        val candidate = channels[(index + delta + channels.size) % channels.size]
        cancelPendingSwitch()
        if (candidate.id == state.selectedChannel?.id) return
        _uiState.value = _uiState.value.copy(pendingSwitchChannel = candidate)
        switchJob = viewModelScope.launch {
            delay(350)
            switchJob = null
            pendingPlaybackChannel = null
            savedState[PLAYING_ID] = candidate.id
            paused = false
            recovery.resetFrameBudget()
            retryJob?.cancel()
            retryCount = 0
            _uiState.value = _uiState.value.copy(
                pendingSwitchChannel = null,
                selectedChannel = candidate,
                homeFocusChannelId = candidate.id,
                playbackError = null,
                playerNotice = null,
            )
            startPlayback(candidate)
            scheduleControlsHide()
            repository.markWatched(candidate.id)
        }
    }

    fun toggleFavorite(channelId: String) {
        if (_uiState.value.screen == AppScreen.PLAYER) onControlsInteraction()
        viewModelScope.launch { repository.toggleFavorite(channelId) }
    }
    fun retry() {
        paused = false
        savedState[PLAYING_ID] = _uiState.value.selectedChannel?.id
        recovery.resetFrameBudget()
        cancelPendingSwitch()
        retryJob?.cancel()
        retryCount = 0
        retryPlayback()
    }
    fun toggleControls() {
        val visible = !_uiState.value.controlsVisible
        _uiState.value = _uiState.value.copy(controlsVisible = visible)
        if (visible) scheduleControlsHide()
    }
    fun showControls() {
        _uiState.value = _uiState.value.copy(controlsVisible = true)
        scheduleControlsHide()
    }
    fun onControlsInteraction() {
        if (_uiState.value.controlsVisible) scheduleControlsHide()
    }
    fun holdControls() { controlsJob?.cancel() }
    fun resumeControlsTimeout() { if (_uiState.value.controlsVisible) scheduleControlsHide() }
    fun hideControls() {
        controlsJob?.cancel()
        _uiState.value = _uiState.value.copy(controlsVisible = false)
    }

    fun enterDigit(digit: Int) {
        val next = (_uiState.value.numericBuffer + digit).takeLast(3)
        _uiState.value = _uiState.value.copy(
            numericBuffer = next,
            controlsVisible = _uiState.value.screen == AppScreen.PLAYER || _uiState.value.controlsVisible,
        )
        if (_uiState.value.screen == AppScreen.PLAYER) scheduleControlsHide()
        numericJob?.cancel()
        numericJob = viewModelScope.launch {
            delay(1_200)
            commitNumericBuffer()
        }
    }

    fun commitNumericBuffer(): Boolean {
        val buffer = _uiState.value.numericBuffer
        if (buffer.isEmpty()) return false
        numericJob?.cancel()
        numericJob = null
        val number = buffer.toIntOrNull()
        val channel = _uiState.value.channels.firstOrNull { it.number == number }
        if (channel == null) {
            if (_uiState.value.screen == AppScreen.PLAYER) {
                _uiState.value = _uiState.value.copy(numericBuffer = "")
                showPlayerNotice("没有 $number 号频道")
            } else {
                _uiState.value = _uiState.value.copy(numericBuffer = "", message = "没有 $number 号频道")
            }
        } else {
            when (_uiState.value.screen) {
                AppScreen.HOME -> {
                    _uiState.value = _uiState.value.copy(
                        numericBuffer = "",
                        selectedGroup = "全部",
                        searchQuery = "",
                        homeFocusChannelId = channel.id,
                        homeFocusRequestVersion = _uiState.value.homeFocusRequestVersion + 1,
                        message = null,
                    )
                }
                AppScreen.PLAYER -> {
                    _uiState.value = _uiState.value.copy(numericBuffer = "")
                    play(channel, preservePlaybackGroup = _uiState.value.playbackChannelIds.contains(channel.id))
                }
                AppScreen.SETUP, AppScreen.SETTINGS -> {
                    _uiState.value = _uiState.value.copy(numericBuffer = "")
                }
            }
        }
        return true
    }

    fun togglePlayback() {
        if (playerManager.player.playWhenReady && !paused) {
            pausePlayback()
            showControls()
        } else resumePlayback()
    }

    fun resumePlayback() {
        paused = false
        savedState[PLAYING_ID] = _uiState.value.selectedChannel?.id
        if (playerManager.player.playbackState == Player.STATE_IDLE) retry() else playerManager.resumeAtLiveEdge()
        showControls()
    }

    fun pausePlayback() {
        paused = true
        savedState.remove<String>(PLAYING_ID)
        retryJob?.cancel()
        if (firstFrameChannelId != null) playerManager.stop()
        cancelFirstFrameTimeout()
        playerManager.pause()
        controlsJob?.cancel()
        _uiState.value = _uiState.value.copy(controlsVisible = true)
    }

    fun cycleAudio() {
        if (_uiState.value.screen == AppScreen.PLAYER) onControlsInteraction()
        val result = playerManager.cycleAudioLanguage()
        when {
            result.trackCount <= 1 -> {
                if (_uiState.value.screen == AppScreen.PLAYER) {
                    showPlayerNotice("当前频道仅有一条默认音轨")
                }
            }
            else -> {
                _uiState.value = _uiState.value.copy(audioLabel = result.language)
                viewModelScope.launch { settings.setAudioLanguage(result.language) }
                if (_uiState.value.screen == AppScreen.PLAYER && result.language != null) {
                    showPlayerNotice("已切换音轨：${result.language}")
                }
            }
        }
    }
    fun toggleSubtitles() {
        if (_uiState.value.screen == AppScreen.PLAYER) onControlsInteraction()
        val enabled = playerManager.setSubtitlesEnabled(!_uiState.value.subtitlesEnabled)
        _uiState.value = _uiState.value.copy(subtitlesEnabled = enabled)
        viewModelScope.launch { settings.setSubtitlesEnabled(enabled) }
    }
    fun resetAudioPreference() {
        playerManager.setPreferredAudioLanguage(null)
        _uiState.value = _uiState.value.copy(audioLabel = null)
        viewModelScope.launch { settings.setAudioLanguage(null) }
    }

    private fun showPlayerNotice(text: String) {
        playerNoticeJob?.cancel()
        _uiState.value = _uiState.value.copy(playerNotice = text)
        playerNoticeJob = viewModelScope.launch {
            delay(PLAYER_NOTICE_DURATION_MS)
            if (_uiState.value.playerNotice == text) {
                _uiState.value = _uiState.value.copy(playerNotice = null)
            }
        }
    }

    fun clearEpg() = viewModelScope.launch {
        repository.clearEpg()
        _uiState.value = _uiState.value.copy(message = "本地节目单缓存已清空")
    }

    fun clearHistory() = viewModelScope.launch {
        repository.clearHistory()
        _uiState.value = _uiState.value.copy(message = "最近观看记录已清空")
    }

    fun clearFavorites() = viewModelScope.launch {
        repository.clearFavorites()
        _uiState.value = _uiState.value.copy(message = "收藏已重置")
    }

    fun runDiagnostics(playlistUrl: String = _uiState.value.config.playlistUrl, epgUrl: String = _uiState.value.config.epgUrl) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(diagnostics = listOf(DiagnosticItem("检查中", DiagnosticStatus.CHECKING, "正在访问局域网服务")))
            val hlsHealth = (_uiState.value.channels.firstOrNull()?.streamUrl?.let(::networkOrigin)
                ?: networkOrigin(playlistUrl)
                ?: "http://192.168.31.200:8090") + "/healthz"
            val epgHealth = (networkOrigin(epgUrl)
                ?: networkOrigin(playlistUrl)
                ?: "http://192.168.31.200:8091") + "/healthz"
            val epgStatus = epgHealth.substringBeforeLast('/') + "/status.json"
            val results = mutableListOf(
                networkMonitor.diagnose(),
                repository.checkUrl("频道列表", playlistUrl),
                repository.checkUrl("节目单", epgUrl),
                repository.checkUrl("EPG 服务", epgHealth),
                repository.checkUrl("EPG 状态", epgStatus),
                repository.checkUrl("HLS 服务", hlsHealth),
            )
            _uiState.value.lastSyncWarning?.let {
                results += DiagnosticItem("最近导入警告", DiagnosticStatus.WARNING, it)
            }
            _uiState.value.lastPlaybackFailure?.let {
                val channelName = _uiState.value.selectedChannel?.name ?: "未知频道"
                results += DiagnosticItem(
                    "最近播放错误",
                    DiagnosticStatus.ERROR,
                    "$channelName，${DIAGNOSTIC_TIME_FORMAT.format(Instant.ofEpochMilli(_uiState.value.lastPlaybackFailureAt))}：${it.detail}",
                )
            }
            _uiState.value.channels.firstOrNull()?.let {
                results += repository.checkUrl("样例频道 HLS", it.streamUrl)
            }
            _uiState.value = _uiState.value.copy(diagnostics = results)
        }
    }

    fun openDiagnostics() {
        savedState.remove<String>(PLAYING_ID)
        cancelPendingPlayback()
        playerManager.stop()
        _uiState.value = _uiState.value.copy(screen = AppScreen.SETTINGS)
        runDiagnostics()
    }

    fun navigateBack() {
        val state = _uiState.value
        if (state.screen == AppScreen.PLAYER && state.controlsVisible) hideControls() else openHome()
    }

    fun pauseForBackground() {
        foreground = false
        recovery.stopped(SystemClock.elapsedRealtime())
        numericJob?.cancel()
        _uiState.value = _uiState.value.copy(numericBuffer = "")
        stopRemoteSetup()
        cancelPendingPlayback()
        playerManager.stop()
    }
    fun resumeAfterForeground() {
        foreground = true
        if (recovery.needsRebuild(SystemClock.elapsedRealtime())) {
            playerManager.rebuild(this)
            if (paused) playerManager.pause()
        }
        val state = _uiState.value
        if (state.screen == AppScreen.PLAYER && !paused) {
            state.selectedChannel?.let { selected ->
                val channel = state.channels.firstOrNull { it.id == selected.id } ?: selected
                _uiState.value = state.copy(selectedChannel = channel)
                recoverChannel(channel)
            }
        }
        restoreTask()
        if (_uiState.value.updateState is UpdateState.PermissionRequired && !appUpdateManager.requiresInstallPermission()) {
            requestUpdateInstall()
        }
    }

    private fun restoreTask() {
        val id = restoreId ?: return
        val state = _uiState.value
        if (!foreground || state.screen != AppScreen.HOME || state.channels.isEmpty()) return
        restoreId = null
        savedState.remove<String>(PLAYING_ID)
        val channel = state.channels.firstOrNull { it.id == id } ?: return
        restoring = true
        play(channel)
    }

    private fun recoverChannel(channel: Channel) {
        retryCount = 0
        recovery.resetFrameBudget()
        retryJob?.cancel()
        _uiState.value = _uiState.value.copy(playbackError = null, firstFrameWait = FirstFrameWait.WAITING_FOR_SERVER)
        retryJob = viewModelScope.launch {
            recovery.awaitEndpoint(channel.streamUrl)
            startPlayback(channel)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) retryCount = 0
        bufferingJob?.cancel()
        _uiState.value = _uiState.value.copy(playbackState = playbackState, showBuffering = false)
        if (playbackState == Player.STATE_BUFFERING && firstFrameChannelId == null) {
            bufferingJob = viewModelScope.launch {
                delay(BUFFERING_HINT_MS)
                if (_uiState.value.playbackState == Player.STATE_BUFFERING && firstFrameChannelId == null) {
                    _uiState.value = _uiState.value.copy(showBuffering = true)
                }
            }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        _uiState.value = _uiState.value.copy(playWhenReady = playWhenReady)
        if (!playWhenReady) {
            controlsJob?.cancel()
        } else if (_uiState.value.controlsVisible) {
            scheduleControlsHide()
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        if (!foreground || paused || _uiState.value.screen != AppScreen.PLAYER) return
        cancelFirstFrameTimeout()
        bufferingJob?.cancel()
        controlsJob?.cancel()
        val snapshot = playerManager.diagnosticSnapshot()
        val httpStatus = generateSequence(error as Throwable) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
            ?.responseCode
        val baseFailure = PlaybackErrorPolicy.classify(error.errorCodeName, httpStatus, error.message)
        val failure = baseFailure.copy(detail = "${baseFailure.detail} [$snapshot]")
        _uiState.value = _uiState.value.copy(
            playbackError = baseFailure.detail,
            showBuffering = false,
            controlsVisible = true,
            lastPlaybackFailure = failure,
            lastPlaybackFailureAt = System.currentTimeMillis(),
        )
        if (retryCount < failure.retryDelaysMillis.size) {
            val delayMillis = failure.retryDelaysMillis[retryCount]
            retryCount += 1
            retryJob?.cancel()
            retryJob = viewModelScope.launch {
                _uiState.value = _uiState.value.copy(playbackError = "${baseFailure.detail}；${delayMillis / 1000} 秒后第 $retryCount/${failure.retryDelaysMillis.size} 次重试")
                delay(delayMillis)
                retryPlayback()
            }
        } else if (failure.retryDelaysMillis.isNotEmpty()) {
            val channel = _uiState.value.selectedChannel ?: return
            retryJob = viewModelScope.launch {
                if (recovery.awaitEndpoint(channel.streamUrl)) {
                    retryCount = 0
                    retryPlayback()
                }
            }
        }
    }

    override fun onRenderedFirstFrame() {
        if (firstFrameChannelId == null) return
        if (playerManager.player.currentMediaItem?.mediaId != firstFrameChannelId) return
        cancelFirstFrameTimeout()
        _uiState.value = _uiState.value.copy(showBuffering = false, playbackError = null)
        if (_uiState.value.controlsVisible) scheduleControlsHide()
    }

    private fun startPlayback(channel: Channel) {
        if (!foreground || paused || _uiState.value.selectedChannel?.id != channel.id) return
        if (!playerManager.canReuseChannel(channel)) armFirstFrameTimeout(channel.id)
        playerManager.play(channel)
    }

    private fun retryPlayback() {
        val channel = _uiState.value.selectedChannel ?: return
        if (!foreground || paused || _uiState.value.screen != AppScreen.PLAYER) return
        _uiState.value = _uiState.value.copy(playbackError = null)
        armFirstFrameTimeout(channel.id)
        playerManager.reload(channel)
        scheduleControlsHide()
    }

    private fun armFirstFrameTimeout(channelId: String) {
        cancelFirstFrameTimeout()
        bufferingJob?.cancel()
        firstFrameChannelId = channelId
        _uiState.value = _uiState.value.copy(firstFrameWait = FirstFrameWait.STARTING, showBuffering = false)
        firstFrameJob = viewModelScope.launch {
            delay(BUFFERING_HINT_MS)
            _uiState.value = _uiState.value.copy(firstFrameWait = FirstFrameWait.CONNECTING)
            delay(SLOW_FIRST_FRAME_MS - BUFFERING_HINT_MS)
            _uiState.value = _uiState.value.copy(firstFrameWait = FirstFrameWait.SLOW)
            delay(FIRST_FRAME_TIMEOUT_MS - SLOW_FIRST_FRAME_MS)
            val isCurrentChannel = firstFrameChannelId == channelId &&
                playerManager.player.currentMediaItem?.mediaId == channelId
            if (!isCurrentChannel || _uiState.value.screen != AppScreen.PLAYER) return@launch
            firstFrameJob = null
            firstFrameChannelId = null
            val snapshot = playerManager.diagnosticSnapshot()
            playerManager.stop()
            val failure = PlaybackErrorPolicy.firstFrameTimeout(snapshot)
            controlsJob?.cancel()
            _uiState.value = _uiState.value.copy(
                firstFrameWait = null,
                showBuffering = false,
                controlsVisible = true,
                playbackError = failure.detail,
                lastPlaybackFailure = failure,
                lastPlaybackFailureAt = System.currentTimeMillis(),
            )
            if (recovery.takeFrameRetry()) {
                playerManager.rebuild(this@MainViewModel)
                retryPlayback()
            }
        }
    }

    private fun cancelFirstFrameTimeout() {
        firstFrameJob?.cancel()
        firstFrameJob = null
        firstFrameChannelId = null
        _uiState.value = _uiState.value.copy(firstFrameWait = null)
    }

    private fun cancelPendingSwitch() {
        switchJob?.cancel()
        switchJob = null
        _uiState.value = _uiState.value.copy(pendingSwitchChannel = null)
    }

    private fun cancelPendingPlayback() {
        restoring = false
        pendingPlaybackChannel = null
        cancelPendingSwitch()
        bufferingJob?.cancel()
        _uiState.value = _uiState.value.copy(showBuffering = false)
        retryJob?.cancel()
        retryJob = null
        cancelFirstFrameTimeout()
    }

    private fun scheduleControlsHide() {
        controlsJob?.cancel()
        controlsJob = viewModelScope.launch {
            delay(5_000)
            if (_uiState.value.shouldAutoHideControls) hideControls()
        }
    }

    override fun onCleared() {
        stopRemoteSetup()
        cancelPendingPlayback()
        playerManager.player.removeListener(this)
        playerManager.release()
    }

    private fun handleRemoteSubmission(submission: RemoteSourceSubmission) {
        if (remoteSetupCoordinator.session.value?.id != submission.sessionId) return
        if (_uiState.value.isTestingSources || _uiState.value.isSyncing) {
            remoteSetupCoordinator.updateResult(submission.sessionId, RemoteSetupPhase.ERROR, "电视正在执行另一项任务，请稍后重试")
            return
        }
        _uiState.value = _uiState.value.copy(
            sourceDraft = SourceDraft(submission.playlistUrl, submission.epgUrl),
            sourceDraftVersion = _uiState.value.sourceDraftVersion + 1,
        )
        viewModelScope.launch { probeSources(submission.playlistUrl, submission.epgUrl, submission.sessionId) }
    }

    private suspend fun probeSources(playlistUrl: String, epgUrl: String, remoteSessionId: String? = null) {
        _uiState.value = _uiState.value.copy(isTestingSources = true, testedSource = null, message = null)
        runCatching { repository.probe(playlistUrl, epgUrl) }
            .onSuccess { probe ->
                val epgSummary = probe.programmeCount?.let { "，节目单 $it 条" } ?: "，节目单不可用或未配置"
                val message = probe.warning ?: "测试通过：${probe.channelCount} 个频道$epgSummary，样例 HLS 可播放"
                _uiState.value = _uiState.value.copy(
                    isTestingSources = false,
                    testedSource = probe,
                    message = message,
                )
                if (remoteSessionId != null) {
                    remoteSetupCoordinator.updateResult(remoteSessionId, RemoteSetupPhase.SUCCESS, message)
                }
            }
            .onFailure { error ->
                val message = error.message ?: "来源测试失败"
                _uiState.value = _uiState.value.copy(
                    isTestingSources = false,
                    testedSource = null,
                    message = message,
                )
                if (remoteSessionId != null) {
                    remoteSetupCoordinator.updateResult(remoteSessionId, RemoteSetupPhase.ERROR, message)
                }
            }
    }

    private companion object {
        const val PLAYING_ID = "playingChannelId"
        const val FIRST_FRAME_TIMEOUT_MS = 30_000L
        const val SLOW_FIRST_FRAME_MS = 8_000L
        const val BUFFERING_HINT_MS = 800L
        const val PLAYER_NOTICE_DURATION_MS = 2_500L
        val DIAGNOSTIC_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault())
    }
}
