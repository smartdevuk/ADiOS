package com.ivor.ivormusic.tv

import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.ivor.ivormusic.data.VideoItem
import com.ivor.ivormusic.remote.TvLink
import kotlinx.coroutines.launch

private const val Columns = 3

private class PagePosition {
    var cursor by mutableStateOf(TvCursor())
    var anchorId by mutableStateOf<String?>(null)
    val grid = LazyGridState()
}

@Composable
internal fun TvBrowser(
    browse: TvBrowseViewModel,
    visible: Boolean,
    link: TvLink,
    phoneSearch: String?,
    onSearchHandled: () -> Unit,
    onPlay: (VideoItem) -> Unit,
    onExit: () -> Unit,
) {
    // Keep positions across playback while removing the browser's key handler
    // and thumbnails from the composition for the duration of a video.
    val positions = remember {
        mutableStateMapOf<TvPage, PagePosition>().apply {
            TvPage.entries.forEach { put(it, PagePosition()) }
        }
    }
    var page by remember { mutableStateOf(TvPage.HOME) }
    var menu by remember { mutableStateOf<TvPage?>(null) }
    if (!visible) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val position = positions.getValue(page)
    val feed = key(page) {
        when (page) {
            TvPage.HOME -> browse.home.collectAsState().value
            TvPage.SEARCH -> browse.search.collectAsState().value
            TvPage.FOLLOWING -> browse.subscriptions.collectAsState().value
            TvPage.HISTORY -> browse.history.collectAsState().value
            TvPage.LINK -> TvFeed()
        }
    }
    val followed by browse.followedIds.collectAsState()
    val history by browse.history.collectAsState()
    val progress = remember(history.videos) { history.videos.associate { it.videoId to it.watchedProgress } }
    var searchOpen by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf<VideoItem?>(null) }
    val focus = remember { FocusRequester() }
    val videos = feed.videos
    val phone = if (page == TvPage.LINK) link.state.collectAsState().value else null
    val count = if (phone != null) 2 else videos.size
    val anchor = remember(videos, position.anchorId) { videos.indexOfFirst { it.videoId == position.anchorId } }
    val cursor = position.cursor.resolveIndex(anchor, count, Columns)
    val selected = videos.getOrNull(cursor.index)
    val hasAction = page != TvPage.HISTORY && videos.isNotEmpty()

    fun pointTo(next: TvCursor) {
        if (next.area == TvArea.MENU) {
            menu = page
        } else {
            position.cursor = next
            position.anchorId = videos.getOrNull(next.index)?.videoId
        }
    }

    fun open(destination: TvPage, newSearch: Boolean = false) {
        menu = null
        page = destination
        if (destination == TvPage.SEARCH && (newSearch || browse.search.value.query.isBlank())) searchOpen = true
    }

    fun search(query: String) {
        options = null
        searchOpen = false
        positions[TvPage.SEARCH] = PagePosition()
        browse.search(query)
        menu = null
        page = TvPage.SEARCH
    }

    fun phoneAction(index: Int) {
        when {
            index == 0 -> open(TvPage.HOME)
            phone?.linked == true -> link.forget()
            else -> link.showPairing()
        }
    }

    fun more() {
        when (page) {
            TvPage.HOME -> browse.loadMoreHome()
            TvPage.SEARCH -> browse.loadMoreSearch()
            else -> Unit
        }
    }

    fun headerAction() {
        if (feed.error != null && feed.hasMore && page != TvPage.SEARCH) {
            more()
            return
        }
        when (page) {
            TvPage.HOME -> browse.refreshHome()
            TvPage.FOLLOWING -> if (followed.isEmpty()) open(TvPage.SEARCH, newSearch = true) else browse.refreshSubscriptions()
            TvPage.SEARCH -> if (feed.error != null && videos.isEmpty()) browse.search(feed.query) else searchOpen = true
            TvPage.HISTORY -> open(TvPage.HOME)
            TvPage.LINK -> phoneAction(cursor.index)
        }
    }

    fun move(direction: TvDirection) {
        val highlighted = menu
        if (highlighted != null) {
            when (direction) {
                TvDirection.UP -> menu = TvPage.entries.getOrNull(highlighted.ordinal - 1) ?: highlighted
                TvDirection.DOWN -> menu = TvPage.entries.getOrNull(highlighted.ordinal + 1) ?: highlighted
                TvDirection.RIGHT -> open(highlighted)
                TvDirection.LEFT -> Unit
            }
        } else {
            val next = cursor.move(direction, count, Columns, hasAction)
            if (next == cursor && direction == TvDirection.DOWN && feed.hasMore &&
                feed.error != null && !feed.loading) more()
            pointTo(next)
        }
    }

    fun remote(event: KeyEvent): Boolean {
        val direction = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> TvDirection.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> TvDirection.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> TvDirection.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> TvDirection.RIGHT
            else -> null
        }
        if (direction != null) {
            if (event.action == KeyEvent.ACTION_DOWN) move(direction)
            return true
        }
        val first = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> if (first) {
                val highlighted = menu
                when {
                    highlighted != null -> open(highlighted, newSearch = true)
                    cursor.area == TvArea.HEADER || selected == null -> headerAction()
                    else -> onPlay(selected)
                }
            }
            KeyEvent.KEYCODE_MENU -> if (first && menu == null && cursor.area == TvArea.CONTENT) options = selected
            KeyEvent.KEYCODE_SEARCH -> if (first) searchOpen = true
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (selected == null || menu != null || cursor.area != TvArea.CONTENT) return false
                if (first) onPlay(selected)
            }
            else -> return false
        }
        return true
    }

    BackHandler {
        when {
            menu == null -> menu = page
            page != TvPage.HOME -> open(TvPage.HOME)
            else -> onExit()
        }
    }
    if (phone != null && menu == null && !searchOpen) {
        // Only accept a code while it is visible on this TV, including after Home/resume.
        LifecycleStartEffect(link) {
            link.showPairing()
            onStopOrDispose { link.hidePairing() }
        }
    }
    LaunchedEffect(phoneSearch) {
        if (phoneSearch != null) {
            search(phoneSearch)
            onSearchHandled()
        }
    }
    LaunchedEffect(searchOpen, options) {
        if (!searchOpen && options == null) focus.requestFocus()
    }
    LaunchedEffect(page, videos, phone?.linked) {
        if (videos.isNotEmpty()) {
            pointTo(cursor)
        } else if (!feed.loading) {
            pointTo(TvCursor())
        }
    }
    LaunchedEffect(page, cursor.index, videos.size, feed.hasMore, feed.error, feed.loading) {
        if (feed.hasMore && feed.error == null && !feed.loading && cursor.index >= videos.size - Columns) more()
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .onPreviewKeyEvent { remote(it.nativeKeyEvent) }.focusRequester(focus).focusable()) {
        Column(Modifier.fillMaxSize().padding(start = 98.dp, end = 40.dp, top = 20.dp)) {
            TvHeader(
                page, feed, hasAction, menu == null && cursor.area == TvArea.HEADER,
                showOptions = selected != null && menu == null && cursor.area == TvArea.CONTENT,
                onAction = ::headerAction,
            )
            if (phone != null) {
                TvLinkScreen(phone, if (menu == null) cursor.index else -1, ::phoneAction)
            } else if (videos.isEmpty()) {
                TvEmptyState(page, feed, followed.isNotEmpty(), menu == null, ::headerAction)
            } else {
                key(page) {
                    VideoGrid(
                        videos, progress, position.grid, cursor.index,
                        showFocus = menu == null && cursor.area == TvArea.CONTENT,
                        onPlay = { index ->
                            pointTo(TvCursor(index = index, preferredColumn = index % Columns))
                            onPlay(videos[index])
                        },
                    )
                }
            }
        }
        if (menu != null) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = .62f)))
        TvRail(page, menu) { open(it, newSearch = true) }
    }

    if (searchOpen) TvSearchDialog(
        initial = browse.search.value.query,
        onClose = { searchOpen = false },
        onSubmit = ::search,
    )
    options?.let { video ->
        TvVideoOptions(
            video = video,
            following = video.channelId in followed,
            onClose = { options = null },
            onPlay = {
                options = null
                onPlay(video)
            },
            onFollow = {
                options = null
                scope.launch {
                    val name = video.channelName.ifBlank { "channel" }
                    val message = when (browse.toggleSubscription(video)) {
                        true -> "Following $name"
                        false -> "Unfollowed $name"
                        null -> "Couldn’t update this channel. Try again."
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            },
        )
    }
}

@Composable
private fun VideoGrid(
    videos: List<VideoItem>,
    progress: Map<String, Float?>,
    grid: LazyGridState,
    index: Int,
    showFocus: Boolean,
    onPlay: (Int) -> Unit,
) {
    // Wait for the first layout, then keep the complete focused tile on screen.
    // Immediate scroll keeps up with a held direction on low-power sticks.
    LaunchedEffect(grid, index, videos.size) {
        withFrameNanos { }
        val layout = grid.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
        val row = index - index % Columns
        val top = layout.visibleItemsInfo.firstOrNull() ?: return@LaunchedEffect
        val bottom = layout.viewportEndOffset - layout.afterContentPadding
        // Keep the previous row for context instead of jumping a full page.
        if (index < top.index || (item != null && item.offset.y < 0)) {
            grid.scrollToItem(row)
        } else if (item == null || item.offset.y + item.size.height > bottom) {
            val spaceAbove = (bottom - (item?.size?.height ?: top.size.height)).coerceAtLeast(0)
            grid.scrollToItem(row, scrollOffset = -spaceAbove)
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(Columns),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 30.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        itemsIndexed(videos, key = { _, video -> video.videoId }) { offset, video ->
            TvVideoTile(
                video, focused = showFocus && offset == index,
                progress = progress[video.videoId] ?: video.watchedProgress,
                onClick = { onPlay(offset) },
            )
        }
    }
}
