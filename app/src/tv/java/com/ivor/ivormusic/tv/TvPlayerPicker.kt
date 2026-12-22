package com.ivor.ivormusic.tv

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import com.ivor.ivormusic.R
import com.ivor.ivormusic.ui.video.VideoPlayerViewModel
import com.ivor.ivormusic.ui.video.currentChapterIndex
import com.ivor.ivormusic.ui.video.formatChapterTime

internal enum class TvPanel(val title: Int, val parent: TvPanel? = null) {
    Settings(R.string.vpc_playback_settings),
    Captions(R.string.vp_captions),
    Chapters(R.string.vp_chapters),
    Quality(R.string.sp_video_quality, Settings),
    Speed(R.string.song_options_speed, Settings)
}

private data class Choice(
    val title: String,
    val detail: String = "",
    val checked: Boolean? = null,
    val choose: () -> Unit
)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun choices(viewModel: VideoPlayerViewModel, panel: TvPanel, onPanel: (TvPanel?) -> Unit): List<Choice> {
    return when (panel) {
        TvPanel.Settings -> {
            val autoplay by viewModel.isAutoplayEnabled.collectAsState()
            val live by viewModel.isLive.collectAsState()
            val quality by viewModel.currentQuality.collectAsState()
            val speed by viewModel.playbackSpeed.collectAsState()
            buildList {
                add(Choice(stringResource(R.string.sp_video_quality), quality?.displayLabel.orEmpty()) {
                    onPanel(TvPanel.Quality)
                })
                if (!live) {
                    add(Choice(stringResource(R.string.song_options_speed), speedLabel(speed)) { onPanel(TvPanel.Speed) })
                }
                add(Choice(stringResource(R.string.vpc_autoplay), checked = autoplay) {
                    viewModel.setAutoplayEnabled(!autoplay)
                })
            }
        }
        TvPanel.Captions -> {
            val tracks by viewModel.captionTracks.collectAsState()
            val selected by viewModel.selectedCaption.collectAsState()
            if (tracks.isEmpty()) return emptyList()
            val off = Choice(stringResource(R.string.vpc_off), checked = selected == null) {
                viewModel.setCaptionTrack(null)
                onPanel(null)
            }
            listOf(off) + tracks.map { track ->
                Choice(track.name, checked = selected == track) {
                    viewModel.setCaptionTrack(track)
                    onPanel(null)
                }
            }
        }
        TvPanel.Chapters -> {
            val chapters by viewModel.chapters.collectAsState()
            val position by viewModel.positionMs.collectAsState()
            val current = currentChapterIndex(chapters, position)
            chapters.mapIndexed { index, chapter ->
                Choice(chapter.title, formatChapterTime(chapter.startMs), index == current) {
                    viewModel.seekToChapter(chapter)
                    onPanel(null)
                }
            }
        }
        TvPanel.Quality -> {
            val qualities by viewModel.selectableQualities.collectAsState()
            val current by viewModel.currentQuality.collectAsState()
            qualities.map { quality ->
                Choice(quality.displayLabel, checked = quality == current) {
                    viewModel.setQuality(quality)
                    onPanel(null)
                }
            }
        }
        TvPanel.Speed -> {
            val speed by viewModel.playbackSpeed.collectAsState()
            listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f).map { rate ->
                Choice(speedLabel(rate), checked = speed == rate) {
                    viewModel.setPlaybackSpeed(rate)
                    onPanel(null)
                }
            }
        }
    }
}

private fun speedLabel(rate: Float) = rate.toString().removeSuffix(".0") + "×"

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun BoxScope.TvPlayerPicker(viewModel: VideoPlayerViewModel, panel: TvPanel, onPanel: (TvPanel?) -> Unit) {
    val rows = choices(viewModel, panel, onPanel)
    val focus = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    var cursor by remember(rows.size) {
        mutableIntStateOf(if (panel == TvPanel.Settings) 0 else rows.indexOfFirst { it.checked == true }.coerceAtLeast(0))
    }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(cursor, rows.size) {
        if (rows.isEmpty()) return@LaunchedEffect
        val layout = list.layoutInfo
        val row = layout.visibleItemsInfo.firstOrNull { it.index == cursor }
        if (row == null || row.offset < 0 || row.offset + row.size > layout.viewportEndOffset) {
            list.scrollToItem((cursor - 2).coerceAtLeast(0))
        }
    }
    Column(
        Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(380.dp)
            .background(colors.background.copy(alpha = .97f))
            .onPreviewKeyEvent { key ->
                val event = key.nativeKeyEvent
                if (event.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> cursor = (cursor - 1).coerceAtLeast(0)
                    KeyEvent.KEYCODE_DPAD_DOWN -> cursor = (cursor + 1).coerceAtMost(rows.lastIndex.coerceAtLeast(0))
                    KeyEvent.KEYCODE_DPAD_LEFT -> if (event.repeatCount == 0) onPanel(panel.parent)
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> if (event.repeatCount == 0) {
                        if (rows.isEmpty()) onPanel(panel.parent) else rows[cursor].choose()
                    }
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .focusRequester(focus).focusable().padding(start = 20.dp, end = 42.dp, top = 32.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(stringResource(panel.title), fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
        if (rows.isEmpty()) {
            val loading by viewModel.isCaptionsLoading.collectAsState()
            val status = when {
                panel == TvPanel.Quality -> R.string.vpc_no_qualities
                loading -> R.string.loading
                else -> R.string.vpc_no_captions
            }
            Text(stringResource(status), color = colors.onSurface, fontSize = 16.sp)
        }
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            itemsIndexed(rows) { index, row ->
                val isFocused = index == cursor
                val tint = if (isFocused) colors.onPrimary else colors.onSurface
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(if (isFocused) colors.primary else colors.surface)
                        .focusProperties { canFocus = false }
                        .semantics {
                            focused = isFocused
                            row.checked?.let { selected = it }
                        }
                        .clickable(role = Role.Button, onClick = row.choose)
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(row.title, Modifier.weight(1f), color = tint, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (row.detail.isNotBlank()) Text(row.detail, color = tint, fontSize = 14.sp)
                    if (row.checked == true) Icon(Icons.Rounded.Check, null, tint = tint)
                    if (panel == TvPanel.Settings && row.checked == false) {
                        Text(stringResource(R.string.vpc_off), color = tint, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}
