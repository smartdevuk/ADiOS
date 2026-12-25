package com.ivor.ivormusic.ui.video

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import com.ivor.ivormusic.remote.SavedTv
import com.ivor.ivormusic.remote.youtubeId
import com.ivor.ivormusic.ui.components.AdaptiveModalSheet
import com.ivor.ivormusic.ui.theme.LocalAdiosPalette
import com.ivor.ivormusic.util.rememberKodaHaptics

internal fun VideoItem.canSendToTv(): Boolean = !BuildConfig.IS_TV && videoId.matches(youtubeId)

/** A single output chooser for Home, the watch page and the video card menu. */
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
    var pairing by rememberSaveable { mutableStateOf(false) }
    var remoteId by rememberSaveable { mutableStateOf<String?>(null) }
    val remote = state.savedTvs.firstOrNull { it.identity == remoteId }
    val subpage = pairing || remote != null

    fun devices() {
        pairing = false
        remoteId = null
        if (!state.busy) link.feedback("")
    }

    fun playSelection() {
        if (video != null && controller.currentVideo.value?.videoId != video.videoId) {
            controller.playVideo(video)
        }
        onDismiss()
    }

    // Never start a video or close a freshly opened sheet on a previous connection.
    // Keep the chooser open on failure so the viewer can select another screen.
    var pendingEvent by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(state.connectionEvent) {
        val before = pendingEvent ?: return@LaunchedEffect
        if (state.connectionEvent > before && state.following) {
            pendingEvent = null
            playSelection()
        }
    }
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
        BackHandler(enabled = subpage) { devices() }
        Column(
            modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 420.dp)
                .fillMaxWidth().imePadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (subpage) {
                    IconButton(onClick = ::devices) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.cd_back))
                    }
                } else if (LocalAdiosPalette.current) AdiosMark()
                else Icon(Icons.Rounded.Tv, null, Modifier.size(28.dp), MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            pairing -> stringResource(R.string.remote_link)
                            remote != null -> remote.name
                            else -> stringResource(R.string.tv_choose_output)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = if (remote != null) remote.address else video?.title
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!state.loaded || state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.cd_close))
                }
            }
            if (state.loaded) key(pairing, remote?.identity) {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.message.isNotBlank()) {
                        Text(
                            state.message,
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        pairing -> PairingForm(state) { address, code, name ->
                            pendingEvent = state.connectionEvent
                            link.pair(address, code, name)
                        }
                        remote != null -> RemoteControls(link, remote.identity, state.busy)
                        else -> {
                            OutputRow(
                                icon = Icons.Rounded.PhoneAndroid,
                                title = stringResource(R.string.tv_this_phone),
                                subtitle = if (state.following) stringResource(R.string.tv_stop_following) else null,
                                selected = !state.following,
                                enabled = true,
                                onClick = {
                                    pendingEvent = null
                                    link.stopFollowing()
                                    playSelection()
                                },
                            )
                            state.savedTvs.forEach { tv ->
                                key(tv.identity) {
                                    val current = state.followingId == tv.identity
                                    OutputRow(
                                        icon = Icons.Rounded.Tv,
                                        title = tv.name,
                                        subtitle = stringResource(
                                            if (tv.nearby) R.string.tv_nearby_detail else R.string.tv_saved_detail,
                                            tv.address,
                                        ),
                                        selected = current,
                                        enabled = !state.busy,
                                        onClick = {
                                            if (current) playSelection() else {
                                                pendingEvent = state.connectionEvent
                                                link.follow(tv.identity)
                                            }
                                        },
                                    ) {
                                        TvOptions(link, tv, state.busy) {
                                            link.feedback("")
                                            remoteId = tv.identity
                                        }
                                    }
                                }
                            }
                            FilledTonalButton(
                                onClick = { link.feedback(""); pairing = true },
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(if (state.savedTvs.isEmpty()) R.string.remote_link else R.string.tv_add_another))
                            }
                            if (!state.following && state.savedTvs.isNotEmpty() && state.message.isBlank()) {
                                Text(
                                    stringResource(R.string.tv_choose_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    options: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { this.selected = selected },
        shape = RoundedCornerShape(20.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = if (options == null) 16.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, null)
            Column(Modifier.weight(1f).padding(vertical = 14.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall,
                        color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
                }
            }
            if (selected) Icon(Icons.Rounded.Check, null)
            options?.invoke()
        }
    }
}

private const val TV_NAME_LIMIT = 40

@Composable
private fun TvOptions(link: PhoneLink, tv: SavedTv, busy: Boolean, onRemote: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var editAddress by rememberSaveable { mutableStateOf(false) }
    var rename by rememberSaveable { mutableStateOf(false) }
    var forget by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = !busy) {
            Icon(Icons.Rounded.MoreVert, stringResource(R.string.tv_options_for, tv.name))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_rename)) },
                onClick = { open = false; rename = true },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tv_remote_controls)) },
                onClick = { open = false; onRemote() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tv_change_address)) },
                onClick = { open = false; editAddress = true },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remote_forget), color = MaterialTheme.colorScheme.error) },
                onClick = { open = false; forget = true },
            )
        }
    }
    if (rename || editAddress) {
        var value by rememberSaveable { mutableStateOf(if (editAddress) tv.address else tv.name) }
        fun dismiss() {
            editAddress = false
            rename = false
        }
        fun save() {
            if (!busy && value.isNotBlank()) {
                if (editAddress) link.changeAddress(tv.identity, value.trim())
                else link.rename(tv.identity, value.trim())
                dismiss()
            }
        }
        AlertDialog(
            onDismissRequest = ::dismiss,
            title = { Text(stringResource(if (editAddress) R.string.tv_change_address else R.string.action_rename)) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.take(if (editAddress) 128 else TV_NAME_LIMIT) },
                    label = { Text(stringResource(if (editAddress) R.string.remote_address else R.string.tv_name)) },
                    supportingText = { Text(if (editAddress) stringResource(R.string.tv_address_help, tv.name) else tv.address) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (editAddress) KeyboardType.Uri else KeyboardType.Text,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                )
            },
            confirmButton = {
                TextButton(onClick = ::save, enabled = !busy && value.isNotBlank()) {
                    Text(stringResource(if (editAddress) R.string.tv_verify_save else R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = ::dismiss) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    if (forget) {
        AlertDialog(
            onDismissRequest = { forget = false },
            title = { Text(stringResource(R.string.tv_forget_named, tv.name)) },
            text = { Text(stringResource(R.string.remote_forget_info)) },
            confirmButton = {
                TextButton(onClick = { forget = false; link.forget(tv.identity) }, enabled = !busy) {
                    Text(stringResource(R.string.remote_forget), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { forget = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun PairingForm(state: PhoneLinkState, pair: (String, String, String) -> Unit) {
    val newTvs = state.devices.filter { tv -> state.savedTvs.none { it.identity == tv.identity } }
    var chosenAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    val address = chosenAddress ?: newTvs.singleOrNull()?.address.orEmpty()
    // Never persist a pairing code or reuse it for another TV.
    var code by remember(address) { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val ready = !state.busy && address.isNotBlank() && code.length == 6
    fun submit() {
        if (ready) {
            focus.clearFocus()
            pair(address.trim(), code, name.trim())
        }
    }

    Text(
        stringResource(R.string.remote_link_steps),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    newTvs.forEach { tv ->
        OutputRow(
            icon = Icons.Rounded.Tv,
            title = tv.name,
            subtitle = tv.address,
            selected = address == tv.address,
            enabled = !state.busy,
            onClick = { chosenAddress = tv.address },
        )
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
        value = name,
        onValueChange = {
            if (address.isNotBlank()) chosenAddress = address
            name = it.take(TV_NAME_LIMIT)
        },
        enabled = !state.busy,
        label = { Text(stringResource(R.string.tv_name_optional)) },
        placeholder = { Text(stringResource(R.string.tv_name_example)) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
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
private fun RemoteControls(link: PhoneLink, identity: String, busy: Boolean) {
    val haptics = rememberKodaHaptics()
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }

    fun key(code: Int) {
        focus.clearFocus()
        haptics.subtle()
        link.key(identity, code)
    }
    fun search() {
        if (query.isNotBlank() && !busy) {
            focus.clearFocus()
            link.search(identity, query.trim())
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
    TextButton(onClick = { link.reconnect(identity) }, enabled = !busy) {
        Text(stringResource(R.string.remote_test))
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
