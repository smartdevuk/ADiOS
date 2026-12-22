package com.ivor.ivormusic.tv

import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import com.ivor.ivormusic.data.VideoItem
import com.ivor.ivormusic.remote.RemoteCommand
import com.ivor.ivormusic.remote.TvLink
import com.ivor.ivormusic.ui.video.VideoPlayerViewModel

private val tvColors = darkColorScheme(
    primary = Color(0xFFB493FF),
    onPrimary = Color(0xFF21123D),
    secondary = Color(0xFF8EE0CA),
    background = Color(0xFF0D0C13),
    onBackground = Color(0xFFFAF9FF),
    surface = Color(0xFF1A1823),
    onSurface = Color(0xFFFAF9FF),
    surfaceVariant = Color(0xFF2C2939),
    onSurfaceVariant = Color(0xFFBDB8CF),
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TvActivity : ComponentActivity() {
    private val browse by viewModels<TvBrowseViewModel>()
    private val player by viewModels<VideoPlayerViewModel>()
    private val link by lazy { TvLink(applicationContext) { handlePhoneCommand(it) } }
    private var phoneSearch by mutableStateOf<String?>(null)
    internal var dialogWindow: Window? = null

    private fun handlePhoneCommand(command: RemoteCommand) {
        if (isFinishing || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        when (command) {
            is RemoteCommand.Key -> {
                // A Compose dialog owns a separate window. Deliver both halves of the
                // key to the same app window, never to another app or the system IME.
                val target = dialogWindow ?: window
                if (!target.decorView.hasWindowFocus()) return
                val recipient = target.callback ?: return
                if (command.keyCode == KeyEvent.KEYCODE_BACK && recipient is OnBackPressedDispatcherOwner) {
                    recipient.onBackPressedDispatcher.onBackPressed()
                    return
                }
                val now = SystemClock.uptimeMillis()
                val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, command.keyCode, 0).apply {
                    source = InputDevice.SOURCE_DPAD
                }
                recipient.dispatchKeyEvent(down)
                recipient.dispatchKeyEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP))
            }
            is RemoteCommand.Video -> {
                phoneSearch = null
                val video = VideoItem(
                    videoId = command.videoId,
                    title = command.title.ifBlank { "YouTube video" },
                    channelName = command.channelName,
                    thumbnailUrl = "https://i.ytimg.com/vi/${command.videoId}/mqdefault.jpg",
                    duration = 0L,
                    viewCount = "",
                )
                if (command.positionMs > 0L) player.playVideoAt(video, command.positionMs)
                else player.playVideo(video)
            }
            is RemoteCommand.Search -> {
                if (player.isExpanded.value) player.closePlayer()
                phoneSearch = command.query
            }
        }
    }

    override fun onStart() {
        super.onStart()
        link.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val systemBars = WindowCompat.getInsetsController(window, window.decorView)
        systemBars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        systemBars.hide(WindowInsetsCompat.Type.systemBars())
        setContent {
            MaterialTheme(colorScheme = tvColors) {
                LaunchedEffect(browse, player) {
                    browse.recommendationFeeds.collect { player.setRecommendationFeeds(it) }
                }
                val expanded by player.isExpanded.collectAsState()
                val video by player.currentVideo.collectAsState()
                val watching = expanded && video != null
                TvBrowser(
                    browse, visible = !watching, link = link,
                    phoneSearch = phoneSearch, onSearchHandled = { phoneSearch = null },
                    onPlay = { player.playVideo(it) }, onExit = { finish() },
                )
                if (watching) TvPlayer(player, browse, onExit = { player.closePlayer() })
            }
        }
    }

    override fun onStop() {
        link.stop()
        // Save the checkpoint and cancel pending loads too, so pressing Home
        // while a stream is resolving cannot start audio behind the launcher.
        if (!isChangingConfigurations && player.isExpanded.value) player.closePlayer()
        super.onStop()
    }
}
