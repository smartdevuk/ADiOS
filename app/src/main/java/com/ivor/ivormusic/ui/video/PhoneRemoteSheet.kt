package com.ivor.ivormusic.ui.video

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ivor.ivormusic.BuildConfig
import com.ivor.ivormusic.R
import com.ivor.ivormusic.data.VideoItem
import com.ivor.ivormusic.remote.PhoneLink
import com.ivor.ivormusic.remote.PhoneLinkState
import com.ivor.ivormusic.remote.youtubeId
import com.ivor.ivormusic.ui.components.AdaptiveModalSheet
import com.ivor.ivormusic.ui.theme.LocalAdiosPalette
import com.ivor.ivormusic.util.rememberKodaHaptics

internal fun VideoItem.canSendToTv(): Boolean = !BuildConfig.IS_TV && videoId.matches(youtubeId)

/** A single remote for Home, the watch page and the video card menu. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun PhoneRemoteSheet(
    onDismiss: () -> Unit,
    video: VideoItem? = null,
    player: VideoPlayerViewModel? = null,
) {
    if (BuildConfig.IS_TV) return
    val context = LocalContext.current
    val link = remember(context) { PhoneLink.get(context) }
    val state by link.state.collectAsStateWithLifecycle()
    val activity = androidx.activity.compose.LocalActivity.current as? androidx.activity.ComponentActivity
    val controller = player ?: if (activity != null) androidx.lifecycle.viewmodel.compose.viewModel<VideoPlayerViewModel>(activity)
        else androidx.lifecycle.viewmodel.compose.viewModel<VideoPlayerViewModel>()
    var advanced by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(link) {
        link.discover()
        onDispose { link.stopDiscovery() }
    }

    AdaptiveModalSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 420.dp)
                .fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (LocalAdiosPalette.current) AdiosMark()
                else Icon(Icons.Rounded.Tv, null, Modifier.size(28.dp), MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.remote_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (state.linked) {
                        val tv = state.devices.firstOrNull { it.address == state.address }
                        Text(
                            stringResource(R.string.remote_linked, tv?.name ?: state.address),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.cd_close))
                }
            }
            if (state.message.isNotBlank()) {
                Text(
                    state.message,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.linked) {
                Text(if (state.following)
                    "Use the normal phone player. Open a video, pause, skip or seek and the TV follows. Keep ADiOS TV open."
                    else "Watch on the TV using your phone’s video player. Both devices need to stay on the same Wi-Fi.")
                if (video != null && controller.currentVideo.value?.videoId != video.videoId) {
                    SendVideo(video, true, state.busy) {
                        controller.playVideo(video)
                        link.follow()
                        onDismiss()
                    }
                }
                Button(onClick = {
                    if (state.following) link.stopFollowing() else link.follow()
                    onDismiss()
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.following) "Unlink from TV" else "Watch on TV")
                }
                if (state.following) {
                    FilledTonalButton(onClick = onDismiss) { Text("Browse videos") }
                } else {
                    TextButton(onClick = { advanced = !advanced }) { Text("Remote and pairing options") }
                    if (advanced) RemoteControls(link, state.busy)
                }
            } else {
                PairingForm(state) { address, code -> link.pair(address, code) }
            }
        }
    }
}

@Composable
private fun SendVideo(video: VideoItem, linked: Boolean, busy: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = linked && !busy,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Rounded.PlayArrow, null,
                tint = if (LocalAdiosPalette.current) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.onPrimaryContainer
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (linked) R.string.remote_send else R.string.remote_pending),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(video.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PairingForm(state: PhoneLinkState, pair: (String, String) -> Unit) {
    var chosenAddress by rememberSaveable { mutableStateOf<String?>(null) }
    val address = chosenAddress ?: state.devices.singleOrNull()?.address.orEmpty()
    // Never persist a pairing code or reuse it for another TV.
    var code by remember(address) { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val ready = !state.busy && address.isNotBlank() && code.length == 6
    fun submit() {
        if (ready) {
            focus.clearFocus()
            pair(address.trim(), code)
        }
    }

    Text(
        stringResource(R.string.remote_link_steps),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    state.devices.forEach { tv ->
        val selected = address == tv.address
        Surface(
            onClick = { chosenAddress = tv.address },
            enabled = !state.busy,
            modifier = Modifier.semantics { this.selected = selected },
            shape = RoundedCornerShape(18.dp),
            color = if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.Tv, null)
                Column(Modifier.weight(1f)) {
                    Text(tv.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(tv.address, style = MaterialTheme.typography.bodySmall)
                }
                if (selected) Icon(Icons.Rounded.Check, null)
            }
        }
    }
    OutlinedTextField(
        value = address,
        onValueChange = { chosenAddress = it.trim().take(128) },
        enabled = !state.busy,
        label = { Text(stringResource(R.string.remote_address)) },
        placeholder = { Text(stringResource(R.string.remote_address_example)) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)
    )
    OutlinedTextField(
        value = code,
        onValueChange = {
            if (address.isNotBlank()) chosenAddress = address
            code = it.filter { digit -> digit in '0'..'9' }.take(6)
        },
        enabled = !state.busy,
        label = { Text(stringResource(R.string.remote_code)) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() })
    )
    Button(onClick = ::submit, enabled = ready, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.remote_link))
    }
}

@Composable
private fun RemoteControls(link: PhoneLink, busy: Boolean) {
    val haptics = rememberKodaHaptics()
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var confirmForget by rememberSaveable { mutableStateOf(false) }

    fun key(code: Int) {
        focus.clearFocus()
        haptics.subtle()
        link.key(code)
    }
    fun search() {
        if (query.isNotBlank() && !busy) {
            focus.clearFocus()
            link.search(query.trim())
        }
    }

    OutlinedTextField(
        value = query,
        onValueChange = { query = it.take(240) },
        label = { Text(stringResource(R.string.remote_search)) },
        trailingIcon = {
            IconButton(onClick = ::search, enabled = query.isNotBlank() && !busy) {
                Icon(Icons.Rounded.Search, stringResource(R.string.remote_search))
            }
        },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() })
    )

    DirectionPad(::key)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(
            onClick = { key(KeyEvent.KEYCODE_BACK) },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.cd_back))
        }
        FilledTonalButton(
            onClick = { key(KeyEvent.KEYCODE_MENU) },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Rounded.Menu, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.remote_menu))
        }
    }

    PlaybackKeys(::key)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { link.reconnect() }, enabled = !busy) {
            Text(stringResource(R.string.remote_test))
        }
        TextButton(onClick = { confirmForget = true }, enabled = !busy) {
            Text(stringResource(R.string.remote_forget), color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(stringResource(R.string.remote_forget_prompt)) },
            text = { Text(stringResource(R.string.remote_forget_info)) },
            confirmButton = {
                TextButton(onClick = { link.forget() }) {
                    Text(stringResource(R.string.remote_forget), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmForget = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun DirectionPad(key: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.size(210.dp)
            .background(colors.surfaceContainerHigh, CircleShape)
            .border(1.dp, colors.outlineVariant, CircleShape)
            .padding(6.dp)
    ) {
        @Composable
        fun Arrow(alignment: Alignment, icon: ImageVector, label: Int, code: Int) {
            IconButton(onClick = { key(code) }, modifier = Modifier.align(alignment).size(60.dp)) {
                Icon(icon, stringResource(label), Modifier.size(36.dp))
            }
        }
        Arrow(Alignment.TopCenter, Icons.Rounded.ExpandLess, R.string.remote_up, KeyEvent.KEYCODE_DPAD_UP)
        Arrow(AbsoluteAlignment.CenterLeft, Icons.Rounded.KeyboardArrowLeft, R.string.remote_left, KeyEvent.KEYCODE_DPAD_LEFT)
        Arrow(AbsoluteAlignment.CenterRight, Icons.Rounded.KeyboardArrowRight, R.string.remote_right, KeyEvent.KEYCODE_DPAD_RIGHT)
        Arrow(Alignment.BottomCenter, Icons.Rounded.ExpandMore, R.string.remote_down, KeyEvent.KEYCODE_DPAD_DOWN)
        Surface(
            onClick = { key(KeyEvent.KEYCODE_DPAD_CENTER) },
            modifier = Modifier.align(Alignment.Center).size(76.dp),
            shape = CircleShape,
            color = colors.primary,
            contentColor = colors.onPrimary
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.remote_ok), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PlaybackKeys(key: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().background(colors.surfaceContainerHigh, RoundedCornerShape(32.dp))
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        IconButton(onClick = { key(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.cd_previous))
        }
        IconButton(onClick = { key(KeyEvent.KEYCODE_MEDIA_REWIND) }) {
            Icon(Icons.Rounded.Replay10, stringResource(R.string.remote_back_ten))
        }
        val label = stringResource(R.string.remote_play_pause)
        Surface(
            onClick = { key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) },
            modifier = Modifier.size(60.dp, 48.dp).semantics { contentDescription = label },
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
            shape = CircleShape
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp))
                Icon(Icons.Rounded.Pause, null, Modifier.size(20.dp))
            }
        }
        IconButton(onClick = { key(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) }) {
            Icon(Icons.Rounded.Forward10, stringResource(R.string.remote_ahead_ten))
        }
        IconButton(onClick = { key(KeyEvent.KEYCODE_MEDIA_NEXT) }) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.cd_next))
        }
    }
}
