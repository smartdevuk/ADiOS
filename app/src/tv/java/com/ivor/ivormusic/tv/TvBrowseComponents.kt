package com.ivor.ivormusic.tv

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ivor.ivormusic.R
import com.ivor.ivormusic.data.VideoItem

// One stable key target owns the grid, even when a lazy row is recycled.
// Each visible choice also exposes its own name, action and selection to accessibility.
internal fun Modifier.remoteTarget(active: Boolean, onClick: () -> Unit) =
    semantics(mergeDescendants = true) { focused = active }
        .focusProperties { canFocus = false }
        .clickable(role = Role.Button, onClick = onClick)

private val TvPage.icon: ImageVector
    get() = when (this) {
        TvPage.HOME -> Icons.Rounded.Home
        TvPage.SEARCH -> Icons.Rounded.Search
        TvPage.FOLLOWING -> Icons.Rounded.Subscriptions
        TvPage.HISTORY -> Icons.Rounded.History
        TvPage.LINK -> Icons.Rounded.PhoneAndroid
    }

@Composable
internal fun TvRail(page: TvPage, menu: TvPage?, onOpen: (TvPage) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val expanded = menu != null
    Column(
        Modifier.fillMaxHeight().width(if (expanded) 236.dp else 88.dp)
            .background(if (expanded) colors.surface else colors.background)
            .padding(start = 29.dp, top = 18.dp, end = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(54.dp)) {
            Image(
                painterResource(R.drawable.ic_launcher_foreground), "ADiOS TV",
                Modifier.size(46.dp).graphicsLayer { scaleX = 1.75f; scaleY = 1.75f },
            )
            if (expanded) {
                Text("AD", Modifier.padding(start = 9.dp), color = colors.onSurface,
                    fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                Text("iOS", color = colors.primary, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Spacer(Modifier.weight(.86f))
        TvPage.entries.forEach { item ->
            val active = item == menu
            val selected = item == page
            val tint = when {
                active -> colors.onPrimary
                selected -> colors.primary
                else -> colors.onSurfaceVariant
            }
            Row(
                Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(16.dp))
                    .background(when {
                        active -> colors.primary
                        selected -> colors.primaryContainer
                        else -> Color.Transparent
                    })
                    .remoteTarget(active) { onOpen(item) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    Icon(item.icon, if (expanded) null else item.label, Modifier.size(23.dp), tint = tint)
                }
                if (expanded) Text(item.label, Modifier.padding(start = 6.dp),
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = tint)
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.weight(1.14f))
    }
}

@Composable
internal fun TvHeader(
    page: TvPage, feed: TvFeed, hasAction: Boolean, active: Boolean,
    showOptions: Boolean, onAction: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(52.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            if (page == TvPage.SEARCH && feed.query.isNotBlank()) "“${feed.query}”" else page.label,
            color = colors.onBackground, fontWeight = FontWeight.Bold, fontSize = 28.sp,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (feed.loading && feed.videos.isNotEmpty()) {
            CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp)
        } else if (feed.error != null && feed.videos.isNotEmpty()) {
            Text("Couldn’t load more", color = colors.onSurfaceVariant, fontSize = 14.sp)
        } else if (showOptions) {
            Icon(Icons.Rounded.Menu, "Menu", Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            Text("Video options", color = colors.onSurfaceVariant, fontSize = 14.sp)
        }
        if (hasAction) {
            val search = page == TvPage.SEARCH
            Box(Modifier.size(38.dp).clip(CircleShape)
                .background(if (active) colors.primary else colors.surfaceVariant)
                .remoteTarget(active, onAction), contentAlignment = Alignment.Center) {
                Icon(
                    if (search) Icons.Rounded.Search else Icons.Rounded.Refresh,
                    if (search) "New search" else "Refresh",
                    Modifier.size(21.dp), tint = if (active) colors.onPrimary else colors.onSurface,
                )
            }
        }
    }
}

@Composable
internal fun TvVideoTile(video: VideoItem, focused: Boolean, progress: Float?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(11.dp)
    Column(Modifier.fillMaxWidth().remoteTarget(focused, onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .graphicsLayer { scaleX = if (focused) 1.035f else 1f; scaleY = scaleX }
                .clip(shape).background(colors.surfaceVariant)
                .then(if (focused) Modifier.border(3.dp, colors.primary, shape) else Modifier),
        ) {
            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(40.dp).align(Alignment.Center),
                tint = colors.onSurfaceVariant)
            AsyncImage(
                model = video.thumbnailUrl ?: "https://i.ytimg.com/vi/${video.videoId}/mqdefault.jpg",
                contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
            if (video.formattedDuration.isNotBlank()) {
                Text(
                    video.formattedDuration,
                    Modifier.align(Alignment.BottomEnd).padding(9.dp)
                        .background(if (video.isLive) colors.errorContainer else Color.Black.copy(alpha = .86f),
                            RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Color.White, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            if (progress != null && progress > 0 && !video.isLive) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(4.dp)
                    .height(3.dp).background(Color.Black.copy(alpha = .6f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(colors.secondary))
                }
            }
        }
        Text(
            video.title, Modifier.padding(top = 8.dp), fontWeight = FontWeight.SemiBold,
            color = if (focused) colors.primary else colors.onSurface,
            fontSize = 16.sp, lineHeight = 19.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOfNotNull(video.channelName, video.uploadedDate).filter { it.isNotBlank() }.joinToString("  ·  "),
            fontSize = 14.sp, lineHeight = 18.sp, color = colors.onSurfaceVariant, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun TvEmptyState(
    page: TvPage, feed: TvFeed, hasFollows: Boolean, active: Boolean, onAction: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().padding(bottom = 52.dp), contentAlignment = Alignment.Center) {
        if (feed.loading) {
            CircularProgressIndicator(Modifier.size(36.dp))
            return@Box
        }
        val message = feed.error ?: when (page) {
            TvPage.HOME -> "No videos available yet"
            TvPage.SEARCH -> if (feed.query.isBlank()) "Find a video or channel" else "No videos found"
            TvPage.FOLLOWING -> if (hasFollows) "No recent uploads" else "Press Menu on a video to follow its channel"
            TvPage.HISTORY -> "Videos you watch on this TV will appear here"
            TvPage.LINK -> return@Box
        }
        val action = when {
            feed.error != null -> "Try again"
            page == TvPage.HISTORY -> "Go to Home"
            page == TvPage.SEARCH || (page == TvPage.FOLLOWING && !hasFollows) -> "Search videos"
            else -> "Refresh"
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Icon(page.icon, null, Modifier.size(40.dp), tint = colors.primary)
            Text(message, fontSize = 20.sp, color = colors.onSurface)
            Text(
                action, Modifier.clip(CircleShape).background(if (active) colors.primary else colors.surfaceVariant)
                    .remoteTarget(active, onAction).padding(horizontal = 24.dp, vertical = 12.dp),
                fontSize = 17.sp, color = if (active) colors.onPrimary else colors.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
