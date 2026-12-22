package com.ivor.ivormusic.tv

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.ivor.ivormusic.R
import com.ivor.ivormusic.ui.video.CaptionOverlay
import com.ivor.ivormusic.ui.video.VideoPlayerViewModel
import com.ivor.ivormusic.ui.video.currentChapterIndex
import com.ivor.ivormusic.ui.video.disableBuiltInSubtitles
import com.ivor.ivormusic.ui.video.formatChapterTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun TvPlayer(viewModel: VideoPlayerViewModel, browse: TvBrowseViewModel, onExit: () -> Unit) {
    val current by viewModel.currentVideo.collectAsState()
    val video = current ?: return
    val player = viewModel.exoPlayer ?: return
    val playing by viewModel.isPlaying.collectAsState()
    val loading by viewModel.isLoading.collectAsState()
    val buffering by viewModel.isBuffering.collectAsState()
    val error by viewModel.playbackError.collectAsState()
    val live by viewModel.isLive.collectAsState()
    val chapters by viewModel.chapters.collectAsState()
    val previous by viewModel.previousTransportVideo.collectAsState()
    val next by viewModel.nextTransportVideo.collectAsState()
    val followed by browse.followedIds.collectAsState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var target by remember(video.videoId) { mutableStateOf(TvTransport.Timeline) }
    var panel by remember(video.videoId) { mutableStateOf<TvPanel?>(null) }
    var lastInput by remember { mutableLongStateOf(0L) }
    var scrubMs by remember(video.videoId) { mutableStateOf<Long?>(null) }
    var lastSeek by remember { mutableLongStateOf(0L) }
    val buttons = buildList {
        if (previous != null || !(live || video.isLive)) add(TvTransport.Previous)
        add(TvTransport.Play)
        if (next != null) add(TvTransport.Next)
        if (!video.channelId.isNullOrBlank()) add(TvTransport.Follow)
        if (chapters.isNotEmpty()) add(TvTransport.Chapters)
        add(TvTransport.Captions)
        add(TvTransport.Settings)
    }
    val visible = target != TvTransport.Hidden && panel == null && error == null

    LaunchedEffect(panel, error, video.videoId) {
        if (error != null) panel = null
        if (panel == null) focus.requestFocus()
    }
    LaunchedEffect(buttons) {
        if (!target.onPicture && target !in buttons) target = TvTransport.Play
    }
    LaunchedEffect(visible, playing, lastInput, scrubMs) {
        if (visible && playing && scrubMs == null) {
            delay(5_000)
            target = TvTransport.Hidden
        }
    }
    LaunchedEffect(playing, loading, buffering) {
        if (!playing && !loading && !buffering && target == TvTransport.Hidden) target = TvTransport.Timeline
    }

    fun finishSeek() {
        val position = scrubMs ?: return
        scrubMs = null
        viewModel.seekTo(position)
    }

    // The release commits one seek, even when a long press crossed several chapters.
    // Some remotes lose the release event when their window loses focus.
    LaunchedEffect(scrubMs, lastSeek) {
        if (scrubMs != null) {
            delay(900)
            finishSeek()
        }
    }

    fun activate(action: TvTransport) {
        when (action) {
            TvTransport.Play, TvTransport.Hidden, TvTransport.Timeline -> {
                if (target == TvTransport.Hidden) target = TvTransport.Timeline
                if (buffering && player.playWhenReady) viewModel.pause() else viewModel.togglePlayPause()
            }
            TvTransport.Previous -> viewModel.playPreviousOrRestart()
            TvTransport.Next -> viewModel.playNextOrRelated()
            TvTransport.Follow -> scope.launch { browse.toggleSubscription(video) }
            TvTransport.Chapters -> panel = TvPanel.Chapters
            TvTransport.Captions -> {
                viewModel.ensureCaptionsLoaded()
                panel = TvPanel.Captions
            }
            TvTransport.Settings -> panel = TvPanel.Settings
        }
    }

    BackHandler {
        when {
            error != null -> onExit()
            panel != null -> panel = panel?.parent
            visible -> {
                scrubMs = null
                target = TvTransport.Hidden
            }
            else -> onExit()
        }
    }

    fun handleRemote(event: KeyEvent): Boolean {
        val code = event.keyCode
        val select = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
            code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A
        val pressed = event.action == KeyEvent.ACTION_DOWN
        val first = pressed && event.repeatCount == 0
        if (error != null) {
            if (!select && code != KeyEvent.KEYCODE_MEDIA_PLAY && code != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) return false
            if (first) viewModel.recovery.retry()
            return true
        }
        if (code == KeyEvent.KEYCODE_MENU) {
            if (first) {
                target = TvTransport.Settings
                panel = if (panel == null) TvPanel.Settings else null
            }
            return true
        }
        val left = code == KeyEvent.KEYCODE_DPAD_LEFT
        val right = code == KeyEvent.KEYCODE_DPAD_RIGHT
        val rewind = code == KeyEvent.KEYCODE_MEDIA_REWIND
        val fastForward = code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
        if (panel != null && (select || left || right || code == KeyEvent.KEYCODE_DPAD_UP ||
                    code == KeyEvent.KEYCODE_DPAD_DOWN)) return false
        if (rewind || fastForward || ((left || right) && target.onPicture)) {
            if (!pressed) {
                finishSeek()
                return true
            }
            panel = null
            target = TvTransport.Timeline
            lastInput = event.eventTime
            if ((first || event.eventTime - lastSeek >= 170) && player.isCurrentMediaItemSeekable && player.duration > 0) {
                lastSeek = event.eventTime
                scrubMs = tvSeekTarget(
                    scrubMs ?: player.currentPosition, player.duration, fastForward || right, event.eventTime - event.downTime
                )
            }
            return true
        }
        when {
            left || right -> if (pressed) target = target.horizontal(buttons, right)
            code == KeyEvent.KEYCODE_DPAD_DOWN -> if (pressed) target = target.vertical(down = true)
            code == KeyEvent.KEYCODE_DPAD_UP -> if (pressed) target = target.vertical(down = false)
            select -> if (first) activate(target)
            code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (first) activate(TvTransport.Play)
            code == KeyEvent.KEYCODE_MEDIA_PLAY -> if (first) viewModel.playFromExternal()
            code == KeyEvent.KEYCODE_MEDIA_PAUSE -> if (first) viewModel.pause()
            code == KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (first) viewModel.playPreviousOrRestart()
            code == KeyEvent.KEYCODE_MEDIA_NEXT -> if (first) viewModel.playNextOrRelated()
            code == KeyEvent.KEYCODE_MEDIA_STOP -> if (first) onExit()
            else -> return false
        }
        if (pressed) lastInput = event.eventTime
        return true
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { handleRemote(it.nativeKeyEvent) }
            .focusRequester(focus).focusable()
    ) {
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    useController = false
                    disableBuiltInSubtitles()
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    isFocusable = false
                }
            },
            update = {
                it.player = player
                it.keepScreenOn = playing || buffering || loading
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize()
        )
        if (visible) {
            PlayerChrome(
                viewModel, buttons, target, scrubMs, video.channelId in followed, previous == null,
                onClick = { target = it; activate(it) }
            )
        }
        if (error == null && panel == null) {
            CaptionOverlay(
                cues = viewModel.captionCues.collectAsState().value,
                embeddedCueText = viewModel.embeddedCueText.collectAsState().value,
                player = player,
                bottomPadding = if (visible) 204.dp else 32.dp,
                compact = false,
                textSize = viewModel.captionTextSize.collectAsState().value,
                textColor = viewModel.captionTextColor.collectAsState().value,
                background = viewModel.captionBackground.collectAsState().value
            )
        }
        when {
            error != null -> Column(
                Modifier.align(Alignment.Center).padding(horizontal = 50.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                val advice by viewModel.recovery.connectionAdvice.collectAsState()
                val message = if (advice == null) R.string.sh_playback_failed else R.string.conn_refused_title
                Text(stringResource(message), color = Color.White, fontSize = 24.sp)
                if (advice != null) Text("If this plays on your phone, choose Watch on TV in ADiOS on your phone.", color = MaterialTheme.colorScheme.primary)
                Text(video.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Button(onClick = { viewModel.recovery.retry() }) { Text(stringResource(R.string.action_retry)) }
            }
            panel != null -> key(panel) { TvPlayerPicker(viewModel, panel!!, onPanel = { panel = it }) }
            loading || buffering -> CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PlayerChrome(
    viewModel: VideoPlayerViewModel,
    buttons: List<TvTransport>,
    target: TvTransport,
    scrubMs: Long?,
    following: Boolean,
    restart: Boolean,
    onClick: (TvTransport) -> Unit
) {
    val current by viewModel.currentVideo.collectAsState()
    val video = current ?: return
    val next by viewModel.nextTransportVideo.collectAsState()
    val playing by viewModel.isPlaying.collectAsState()
    val captions by viewModel.selectedCaption.collectAsState()
    val accent = MaterialTheme.colorScheme.primary
    val fade = Color.Black.copy(alpha = .89f)
    Column(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(0f to fade, .3f to Color.Transparent, .47f to Color.Transparent, .72f to fade, 1f to fade)
        ).padding(horizontal = 48.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(video.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (video.channelName.isNotBlank()) {
                    Text(video.channelName, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (target.onPicture) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, null, tint = accent)
                    Text(stringResource(R.string.cz_video_controls), color = Color.White, fontSize = 14.sp)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            next?.let { item ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.ps_up_next), color = accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(item.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            TvTimeline(viewModel, target.onPicture, scrubMs)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                buttons.forEach { action ->
                    val (icon, label) = when (action) {
                        TvTransport.Previous -> if (restart) Icons.Rounded.Replay to R.string.vp_restart_video
                            else Icons.Rounded.SkipPrevious to R.string.cd_previous
                        TvTransport.Play -> if (playing) Icons.Rounded.Pause to R.string.cd_pause
                            else Icons.Rounded.PlayArrow to R.string.cd_play
                        TvTransport.Next -> Icons.Rounded.SkipNext to R.string.cd_next
                        TvTransport.Follow -> if (following) Icons.Rounded.Check to R.string.artist_following
                            else Icons.Rounded.Add to R.string.artist_follow
                        TvTransport.Chapters -> Icons.Rounded.FormatListNumbered to R.string.vp_chapters
                        TvTransport.Captions -> (if (captions == null) Icons.Rounded.ClosedCaptionOff
                            else Icons.Rounded.ClosedCaption) to R.string.vp_captions
                        TvTransport.Settings -> Icons.Rounded.Settings to R.string.cd_settings
                        else -> return@forEach
                    }
                    TvControl(icon, stringResource(label), target == action, Modifier.weight(1f)) { onClick(action) }
                }
            }
        }
    }
}

@Composable
private fun TvControl(icon: ImageVector, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.focusProperties { canFocus = false }
            .semantics { focused = selected }
            .clickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            Modifier.size(46.dp).clip(CircleShape)
                .background(if (selected) colors.primary else colors.surface.copy(alpha = .87f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = if (selected) colors.onPrimary else Color.White, modifier = Modifier.size(28.dp))
        }
        Text(label, color = if (selected) colors.primary else Color.White, fontSize = 14.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TvTimeline(viewModel: VideoPlayerViewModel, selected: Boolean, scrubMs: Long?) {
    val chapters by viewModel.chapters.collectAsState()
    val duration by viewModel.durationMs.collectAsState()
    val position by viewModel.positionMs.collectAsState()
    val live by viewModel.isLive.collectAsState()
    val current = scrubMs ?: position
    val chapter = chapters.getOrNull(currentChapterIndex(chapters, current))
    val tint = if (selected) MaterialTheme.colorScheme.primary else Color.White
    Column {
        if (chapter != null) {
            Text(chapter.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        Row(
            Modifier.fillMaxWidth().semantics { focused = selected },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selected && duration > 0) Icon(Icons.Rounded.Replay10, stringResource(R.string.vp_rewind), tint = tint)
            Text(formatChapterTime(current), fontSize = 15.sp, color = tint)
            LinearProgressIndicator(
                progress = { if (duration > 0L) (current.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.weight(1f).height(if (selected) 6.dp else 4.dp),
                color = tint, trackColor = Color.White.copy(alpha = .3f)
            )
            Text(if (live) stringResource(R.string.badge_live) else formatChapterTime(duration),
                fontSize = 15.sp, color = Color.White)
            if (selected && duration > 0) Icon(Icons.Rounded.Forward10, stringResource(R.string.vp_forward), tint = tint)
        }
    }
}
