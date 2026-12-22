package com.ivor.ivormusic.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
                TvBrowser(browse, visible = !watching, onPlay = { player.playVideo(it) }, onExit = { finish() })
                if (watching) TvPlayer(player, browse, onExit = { player.closePlayer() })
            }
        }
    }

    override fun onStop() {
        // Save the checkpoint and cancel pending loads too, so pressing Home
        // while a stream is resolving cannot start audio behind the launcher.
        if (!isChangingConfigurations && player.isExpanded.value) player.closePlayer()
        super.onStop()
    }
}
