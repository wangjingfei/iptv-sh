@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.wangjingfei.hometv.ui

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.ViewModelProvider
import com.wangjingfei.hometv.MainActivity
import com.wangjingfei.hometv.data.AppDatabase
import com.wangjingfei.hometv.data.ChannelEntity
import com.wangjingfei.hometv.data.SettingsRepository
import com.wangjingfei.hometv.data.SourceConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule

class RemoteNavigationTest {
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(SeedConfiguredHomeRule())
        .around(composeRule)

    @Test
    fun configuredHomeSupportsPlayerAndSettingsRemotePaths() {
        composeRule.waitUntilAtLeastOneExists(hasTestTag("home-current-channel"), DEVICE_TIMEOUT_MS)
        waitUntilFocused("home-current-channel")

        pressDigits(KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_1)
        composeRule.waitUntil(DEVICE_TIMEOUT_MS) {
            runCatching {
                composeRule.onNodeWithTag("home-current-channel-901", useUnmergedTree = true).assertIsDisplayed()
            }.isSuccess
        }
        waitUntilFocused("home-current-channel")

        press("home-current-channel", Key.DirectionRight)
        waitUntilFocused("home-programme-action")
        press("home-programme-action", Key.DirectionLeft)
        waitUntilFocused("home-current-channel")

        press("home-current-channel", Key.Enter)
        composeRule.waitUntilAtLeastOneExists(hasTestTag("player-overlay"), DEVICE_TIMEOUT_MS)
        waitUntilFocused("player-current-channel")

        press("player-current-channel", Key.DirectionRight)
        waitUntilFocused("player-channel-902")
        press("player-channel-902", Key.DirectionRight)
        waitUntilFocused("player-channel-903")
        press("player-channel-903", Key.DirectionRight)
        waitUntilFocused("player-channel-904")
        press("player-channel-904", Key.DirectionRight)
        waitUntilFocused("player-channel-905")
        press("player-channel-905", Key.DirectionRight)
        waitUntilFocused("player-channel-905")

        pressBack()
        composeRule.waitUntilDoesNotExist(hasTestTag("player-overlay"), DEVICE_TIMEOUT_MS)
        waitUntilFocused("player-root")

        pressBack()
        composeRule.waitUntilAtLeastOneExists(hasTestTag("home-current-channel"), DEVICE_TIMEOUT_MS)
        waitUntilFocused("home-current-channel")

        press("home-current-channel", Key.DirectionLeft)
        composeRule.waitUntil(DEVICE_TIMEOUT_MS) {
            runCatching {
                composeRule.onNodeWithTag("home-current-channel-900", useUnmergedTree = true).assertIsDisplayed()
            }.isSuccess
        }
        waitUntilFocused("home-current-channel")
        press("home-current-channel", Key.DirectionLeft)
        waitUntilFocused("home-selected-group")
        press("home-selected-group", Key.DirectionUp)
        waitUntilFocused("home-settings")
        press("home-settings", Key.DirectionLeft)
        waitUntilFocused("home-sync")
        press("home-sync", Key.DirectionLeft)
        waitUntilFocused("home-search")
        composeRule.waitUntilDoesNotExist(hasTestTag("home-search-input"), DEVICE_TIMEOUT_MS)
        press("home-search", Key.Enter)
        composeRule.waitUntilAtLeastOneExists(hasTestTag("home-search-input"), DEVICE_TIMEOUT_MS)
        waitUntilFocused("home-search-input")
        pressSystemBack()
        waitUntilFocused("home-search")
        composeRule.waitUntilDoesNotExist(hasTestTag("home-search-input"), DEVICE_TIMEOUT_MS)
        press("home-search", Key.DirectionDown)
        waitUntilFocused("home-selected-group")
        press("home-selected-group", Key.DirectionDown)
        waitUntilFocused("home-current-channel")
        press("home-current-channel", Key.DirectionLeft)
        waitUntilFocused("home-selected-group")
        press("home-selected-group", Key.DirectionUp)
        waitUntilFocused("home-settings")
        press("home-settings", Key.Enter)

        composeRule.onNodeWithTag("settings-root").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-update").assertIsDisplayed()
        waitUntilFocused("settings-back")
        press("settings-back", Key.DirectionDown)
        waitUntilFocused("settings-playlist")
        press("settings-playlist", Key.DirectionDown)
        waitUntilFocused("settings-epg")
        press("settings-epg", Key.DirectionDown)
        waitUntilFocused("settings-test")
        press("settings-test", Key.DirectionRight)
        waitUntilFocused("settings-diagnostics")
        press("settings-diagnostics", Key.DirectionRight)
        waitUntilFocused("settings-phone")
        press("settings-phone", Key.DirectionRight)
        waitUntilFocused("settings-update")
        press("settings-update", Key.DirectionLeft)
        waitUntilFocused("settings-phone")
        press("settings-phone", Key.DirectionLeft)
        waitUntilFocused("settings-diagnostics")
        press("settings-diagnostics", Key.DirectionLeft)
        waitUntilFocused("settings-test")
        press("settings-test", Key.DirectionUp)
        waitUntilFocused("settings-epg")
        press("settings-epg", Key.DirectionUp)
        waitUntilFocused("settings-playlist")
        press("settings-playlist", Key.DirectionUp)
        waitUntilFocused("settings-back")
        press("settings-back", Key.Enter)

        composeRule.waitUntilAtLeastOneExists(hasTestTag("home-current-channel"), DEVICE_TIMEOUT_MS)
        waitUntilFocused("home-current-channel")
    }

    private fun press(tag: String, key: Key) {
        composeRule.onNodeWithTag(tag).performKeyInput {
            keyDown(key)
            keyUp(key)
        }
        composeRule.waitForIdle()
    }

    private fun pressDigits(vararg keyCodes: Int) {
        composeRule.runOnUiThread {
            keyCodes.forEach { keyCode ->
                composeRule.activity.onKeyDown(keyCode, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            }
        }
    }

    private fun pressBack() {
        composeRule.runOnUiThread {
            ViewModelProvider(composeRule.activity)[MainViewModel::class.java].navigateBack()
        }
        composeRule.waitForIdle()
    }

    private fun pressSystemBack() {
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }

    private fun waitUntilFocused(tag: String) {
        composeRule.waitUntil(DEVICE_TIMEOUT_MS) {
            runCatching { composeRule.onNodeWithTag(tag).assertIsFocused() }.isSuccess
        }
    }

    private class SeedConfiguredHomeRule : ExternalResource() {
        private val context = ApplicationProvider.getApplicationContext<Context>()
        private val settings = SettingsRepository(context)
        private lateinit var originalConfig: SourceConfig
        private var originalLastChannelId: String? = null
        private var originalLastSyncAt: Long = 0L
        private var originalTestChannels: List<ChannelEntity> = emptyList()

        override fun before() = runBlocking {
            originalConfig = settings.config.first()
            originalLastChannelId = settings.lastChannelId.first()
            originalLastSyncAt = settings.lastSyncAt.first()
            withDatabase { database ->
                originalTestChannels = database.iptvDao().getChannels().filter { it.id in TEST_CHANNEL_IDS }
                database.iptvDao().upsertChannels(
                    TEST_CHANNEL_NUMBERS.map { number ->
                        ChannelEntity(
                            id = testChannelId(number),
                            name = "遥控器测试频道 $number",
                            streamUrl = "http://127.0.0.1:65534/unavailable-$number/index.m3u8",
                            groupName = "测试",
                            channelNumber = number,
                        )
                    },
                )
            }
            settings.saveConfig(originalConfig.playlistUrl, originalConfig.epgUrl, complete = true)
            settings.setLastChannel(testChannelId(900))
            settings.setLastSyncAt(System.currentTimeMillis())
        }

        override fun after() = runBlocking {
            withDatabase { database ->
                val placeholders = TEST_CHANNEL_IDS.joinToString(",") { "?" }
                database.openHelper.writableDatabase.execSQL(
                    "DELETE FROM channels WHERE id IN ($placeholders)",
                    TEST_CHANNEL_IDS.toTypedArray(),
                )
                if (originalTestChannels.isNotEmpty()) database.iptvDao().upsertChannels(originalTestChannels)
            }
            settings.saveConfig(originalConfig.playlistUrl, originalConfig.epgUrl, originalConfig.setupComplete)
            originalLastChannelId?.let { settings.setLastChannel(it) } ?: settings.clearLastChannel()
            settings.setLastSyncAt(originalLastSyncAt)
        }

        private suspend fun withDatabase(block: suspend (AppDatabase) -> Unit) {
            val database = Room.databaseBuilder(context, AppDatabase::class.java, "home-tv.db")
                .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
                .build()
            try {
                block(database)
            } finally {
                database.close()
            }
        }
    }

    private companion object {
        const val DEVICE_TIMEOUT_MS = 30_000L
        val TEST_CHANNEL_NUMBERS = (900..905).toList()
        fun testChannelId(number: Int): String = "codex-remote-navigation-test-$number"
        val TEST_CHANNEL_IDS = TEST_CHANNEL_NUMBERS.map(::testChannelId).toSet()
    }
}
