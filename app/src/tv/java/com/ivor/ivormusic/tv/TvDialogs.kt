package com.ivor.ivormusic.tv

import android.view.KeyEvent
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.ivor.ivormusic.data.VideoItem

@Composable
private fun TvDialog(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val activity = LocalActivity.current as? TvActivity
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(activity, window) {
            activity?.dialogWindow = window
            onDispose {
                if (activity?.dialogWindow === window) activity?.dialogWindow = null
            }
        }
        Surface(shape = RoundedCornerShape(20.dp), modifier = Modifier.widthIn(max = 470.dp).fillMaxWidth()) {
            Column(Modifier.padding(26.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
        }
    }
}

@Composable
internal fun DialogChoice(
    label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick, modifier = modifier.heightIn(min = 46.dp), enabled = enabled,
        interactionSource = interactions, shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (focused) colors.primary else colors.surfaceVariant,
            contentColor = if (focused) colors.onPrimary else colors.onSurface,
        ),
    ) {
        Text(label, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun TvSearchDialog(initial: String, onClose: () -> Unit, onSubmit: (String) -> Unit) {
    TvDialog(onClose) {
        var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
        val entry = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        val query = value.text.trim()
        fun submit() {
            if (query.isNotEmpty()) {
                keyboard?.hide()
                onSubmit(query)
            }
        }
        Text("Search YouTube", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value, onValueChange = { value = it }, singleLine = true,
            placeholder = { Text("Video, channel or topic") },
            modifier = Modifier.fillMaxWidth().focusRequester(entry).onPreviewKeyEvent {
                val event = it.nativeKeyEvent
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER -> {
                        if (event.action == KeyEvent.ACTION_DOWN) keyboard?.show()
                        true
                    }
                    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) submit()
                        true
                    }
                    else -> false
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }, onDone = { submit() }),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DialogChoice("Search", Modifier.weight(1f), query.isNotEmpty()) { submit() }
            DialogChoice("Cancel", Modifier.weight(1f), onClick = onClose)
        }
        LaunchedEffect(Unit) {
            entry.requestFocus()
            // Give Android TV's input connection a frame to attach to this dialog.
            withFrameNanos { }
            keyboard?.show()
        }
    }
}

@Composable
internal fun TvVideoOptions(
    video: VideoItem, following: Boolean, onClose: () -> Unit, onPlay: () -> Unit, onFollow: () -> Unit,
) {
    TvDialog(onClose) {
        val first = remember { FocusRequester() }
        Text(video.title, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (video.channelName.isNotBlank()) {
            Text(video.channelName, color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DialogChoice("Play", Modifier.fillMaxWidth().focusRequester(first), onClick = onPlay)
        DialogChoice(if (following) "Unfollow channel" else "Follow channel", Modifier.fillMaxWidth(), onClick = onFollow)
        DialogChoice("Cancel", Modifier.fillMaxWidth(), onClick = onClose)
        LaunchedEffect(Unit) { first.requestFocus() }
    }
}
