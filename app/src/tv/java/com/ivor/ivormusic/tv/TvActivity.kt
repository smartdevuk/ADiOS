package com.ivor.ivormusic.tv

import android.os.Bundle
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import androidx.media3.common.Player
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import com.ivor.ivormusic.remote.FollowReceiver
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
    primary = Color(0xFF45E9CD),
    onPrimary = Color(0xFF052620),
    primaryContainer = Color(0xFF103632),
    onPrimaryContainer = Color(0xFF45E9CD),
    secondary = Color(0xFF45E9CD),
    tertiary = Color(0xFFFFBF69),
    background = Color(0xFF080C11),
    onBackground = Color(0xFFF4F7FB),
    surface = Color(0xFF10171F),
    onSurface = Color(0xFFF4F7FB),
    surfaceVariant = Color(0xFF1A252F),
    surfaceContainer = Color(0xFF10171F),
    surfaceContainerHigh = Color(0xFF1A252F),
    surfaceTint = Color.Transparent,
    onSurfaceVariant = Color(0xFFAAB8C9),
    outline = Color(0xFF506778),
    outlineVariant = Color(0xFF293541),
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TvActivity : ComponentActivity() {
    private val browse by viewModels<TvBrowseViewModel>()
    private val player by viewModels<VideoPlayerViewModel>()
    private val receiver by lazy {
        FollowReceiver(applicationContext) {
            if (player.isExpanded.value) player.closePlayer()
            phoneSearch = null
        }
    }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        receiver.handle(event) || super.dispatchKeyEvent(event)

    private val link by lazy { TvLink(applicationContext, receiver) { handlePhoneCommand(it) } }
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
        com.ivor.ivormusic.data.AppUpdates.checkTv(this)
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
                val linkedPlayer by receiver.player.collectAsState()
                val watching = expanded && video != null
                TvBrowser(
                    browse, visible = !watching && linkedPlayer == null, link = link,
                    phoneSearch = phoneSearch, onSearchHandled = { phoneSearch = null },
                    onPlay = { player.playVideo(it) }, onExit = { finish() },
                )
                val tv = linkedPlayer
                if (tv != null) {
                    // Keep the picture visible through short buffer fluctuations.
                    var buffering by remember(tv) { mutableStateOf(tv.playbackState == Player.STATE_BUFFERING) }
                    var spinner by remember(tv) { mutableStateOf(false) }
                    DisposableEffect(tv) {
                        val listener = object : Player.Listener {
                            override fun onPlaybackStateChanged(playbackState: Int) {
                                buffering = playbackState == Player.STATE_BUFFERING
                            }
                        }
                        tv.addListener(listener)
                        buffering = tv.playbackState == Player.STATE_BUFFERING
                        onDispose { tv.removeListener(listener) }
                    }
                    LaunchedEffect(tv, buffering) {
                        if (buffering) delay(450)
                        spinner = buffering
                    }
                    AndroidView(
                        factory = { ctx -> PlayerView(ctx).apply {
                            useController = false
                            keepScreenOn = true
                        } },
                        update = {
                            it.player = tv
                            it.setShowBuffering(if (spinner && buffering) PlayerView.SHOW_BUFFERING_ALWAYS
                                else PlayerView.SHOW_BUFFERING_NEVER)
                        },
                        onRelease = { it.player = null },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (watching) TvPlayer(player, browse, onExit = { player.closePlayer() })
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
