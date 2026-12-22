package com.ivor.ivormusic.tv

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ivor.ivormusic.data.LocalSubscription
import com.ivor.ivormusic.data.LocalSubscriptionsRepository
import com.ivor.ivormusic.data.NotInterestedRepository
import com.ivor.ivormusic.data.PlaybackProfile
import com.ivor.ivormusic.data.PlaybackRecommendationFeeds
import com.ivor.ivormusic.data.ProfileManager
import com.ivor.ivormusic.data.RequestPriority
import com.ivor.ivormusic.data.VideoHistoryRepository
import com.ivor.ivormusic.data.VideoItem
import com.ivor.ivormusic.data.YouTubeRateLimit
import com.ivor.ivormusic.data.YouTubeRepository
import java.time.Year
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal data class TvFeed(
    val videos: List<VideoItem> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val hasMore: Boolean = false,
    val query: String = "",
    // Only Home pages drawn from this profile's history have a positive offset.
    val seedOffset: Int = 0,
) {
    fun append(page: List<VideoItem>, more: Boolean = true): TvFeed {
        val unique = (videos + page).distinctBy { it.videoId }
        return copy(videos = unique, hasMore = more && unique.size > videos.size)
    }
}

/** The TV app has its own device-local profile and uses ADiOS's shared playback stores. */
internal class TvBrowseViewModel(application: Application) : AndroidViewModel(application) {
    private val profiles = ProfileManager(application)
    private val owner = PlaybackProfile(profiles.active())
    private val watchHistory = VideoHistoryRepository(application)
    private val following = LocalSubscriptionsRepository(application)
    private val hidden = NotInterestedRepository(application)
    private val resolvedChannels = MutableStateFlow<Map<String, String>>(emptyMap())
    private val toggles = mutableMapOf<String, Deferred<Boolean?>>()

    // The first-run Home and an explicit search can use the same words. Each
    // repository owns its search cursors, so paging one never advances the other.
    private val repository by lazy { YouTubeRepository(application) }
    private val searchRepository by lazy { YouTubeRepository(application) }
    private val popularQuery = "trending videos ${Year.now().value}"
    private val homeState = MutableStateFlow(TvFeed())
    private val searchState = MutableStateFlow(TvFeed())
    private val subscriptionsState = MutableStateFlow(TvFeed())
    private var homeJob: Job? = null
    private var searchJob: Job? = null
    private var subscriptionsJob: Job? = null

    val home = visible(homeState)
    val search = visible(searchState)
    val subscriptions = visible(subscriptionsState)
    val history = visible(watchHistory.history.map { TvFeed(videos = it) })
    val followedIds: StateFlow<Set<String>> = following.subscriptions
        .map { channels -> channels.mapTo(mutableSetOf()) { it.channelId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val recommendationFeeds: Flow<PlaybackRecommendationFeeds> =
        combine(home, subscriptions) { current, uploads ->
            PlaybackRecommendationFeeds(
                profile = owner,
                home = if (current.seedOffset > 0) current.videos else emptyList(),
                subscriptions = uploads.videos,
            )
        }.distinctUntilChanged()

    init {
        refreshHome()
        viewModelScope.launch {
            following.subscriptions.collect { loadSubscriptions(it, force = false) }
        }
    }

    private fun visible(source: Flow<TvFeed>): StateFlow<TvFeed> =
        combine(source, hidden.hiddenVideos, hidden.blockedChannels, resolvedChannels) { feed, _, _, ids ->
            val videos = feed.videos.mapNotNull { video ->
                if (video.videoId.isBlank() || video.access != null) return@mapNotNull null
                val channel = ids[video.videoId]
                val item = if (channel != null && video.channelId.isNullOrBlank()) {
                    video.copy(channelId = channel)
                } else video
                item.takeUnless(hidden::isFiltered)
            }
            feed.copy(videos = videos)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, TvFeed())

    fun refreshHome() {
        homeJob?.cancel()
        homeJob = request(homeState, homeState.value.copy(hasMore = false)) {
            val seeds = watchHistory.history.value
            val picks = if (seeds.isEmpty()) emptyList() else repository.getTasteBasedVideos()
            if (picks.isNotEmpty()) {
                TvFeed(seedOffset = SEEDS_PER_PAGE).append(picks, seeds.size > SEEDS_PER_PAGE)
            } else {
                val videos = if (YouTubeRateLimit.isHeld()) emptyList() else repository.searchVideos(popularQuery)
                if (videos.isEmpty()) throw java.io.IOException("Video Home unavailable")
                TvFeed().append(videos)
            }
        }
    }

    fun loadMoreHome() {
        val current = homeState.value
        if (current.loading || !current.hasMore) return
        homeJob = request(homeState, current) {
            withContext(RequestPriority.Automatic) {
                if (current.seedOffset > 0) {
                    val page = repository.getTasteBasedVideos(current.seedOffset)
                    val next = current.seedOffset + SEEDS_PER_PAGE
                    current.copy(seedOffset = next).append(page, watchHistory.history.value.size > next)
                } else {
                    current.append(repository.searchVideosNext(popularQuery))
                }
            }
        }
    }

    fun search(query: String) {
        searchJob?.cancel()
        val fresh = TvFeed(query = query.trim())
        if (fresh.query.isEmpty()) {
            searchState.value = fresh
            return
        }
        searchJob = request(searchState, fresh) {
            fresh.append(searchRepository.searchVideos(fresh.query))
        }
    }

    fun loadMoreSearch() {
        val current = searchState.value
        if (current.loading || !current.hasMore) return
        searchJob = request(searchState, current) {
            withContext(RequestPriority.Automatic) {
                current.append(searchRepository.searchVideosNext(current.query))
            }
        }
    }

    fun refreshSubscriptions() = loadSubscriptions(following.getAll(), force = true)

    private fun loadSubscriptions(channels: List<LocalSubscription>, force: Boolean) {
        subscriptionsJob?.cancel()
        if (channels.isEmpty()) {
            subscriptionsState.value = TvFeed()
            return
        }
        val ids = channels.mapTo(HashSet()) { it.channelId }
        val retained = subscriptionsState.value.videos.filter { it.channelId in ids }
        subscriptionsJob = request(subscriptionsState, TvFeed(videos = retained)) {
            val videos = withContext(RequestPriority.Automatic) {
                repository.getLocalSubscriptionsFeed(channels, forceFresh = force)
            }
            if (videos.isEmpty()) throw java.io.IOException("No channel uploads available")
            TvFeed(videos = videos)
        }
    }

    /** Coalesce repeated remote presses while a card's missing channel ID is resolved. */
    suspend fun toggleSubscription(video: VideoItem): Boolean? = withContext(Dispatchers.Main.immediate) {
        toggles[video.videoId]?.let { return@withContext it.await() }
        val toggle = viewModelScope.async(start = CoroutineStart.LAZY) {
            try {
                val id = video.channelId?.takeIf { it.isNotBlank() }
                    ?: video.collaborators.firstOrNull()?.channelId
                    ?: resolvedChannels.value[video.videoId]
                    ?: repository.getVideoChannelId(video.videoId)
                if (id.isNullOrBlank() || owner != PlaybackProfile(profiles.active())) return@async null
                if (video.channelId.isNullOrBlank()) {
                    resolvedChannels.value += video.videoId to id
                }
                following.toggle(LocalSubscription(id, video.channelName.ifBlank { id }, video.channelIconUrl))
            } finally {
                toggles.remove(video.videoId)
            }
        }
        toggles[video.videoId] = toggle
        toggle.await()
    }

    private fun request(
        state: MutableStateFlow<TvFeed>,
        base: TvFeed,
        load: suspend () -> TvFeed,
    ): Job {
        val previous = base.copy(loading = false, error = null)
        state.value = base.copy(loading = true, error = null)
        return viewModelScope.launch {
            // A blocking extractor may outlive the timeout. Only the awaiting
            // job owns UI state, so a slow response can never replace a retry.
            val work = viewModelScope.async(Dispatchers.IO) { load() }
            val result = try {
                val page = withTimeout(25_000L) { work.await() }
                if (page.videos == previous.videos && (offline() || YouTubeRateLimit.isHeld())) {
                    previous.copy(error = loadError())
                } else page.copy(loading = false, error = null)
            } catch (_: TimeoutCancellationException) {
                previous.copy(error = "YouTube took too long to respond.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                previous.copy(error = loadError())
            } finally {
                work.cancel()
            }
            if (owner == PlaybackProfile(profiles.active())) state.value = result
        }
    }

    private fun offline(): Boolean {
        val manager = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
            ?: return false
        return try {
            manager.getNetworkCapabilities(manager.activeNetwork)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun loadError(): String = when {
        YouTubeRateLimit.isHeld() -> "YouTube has limited requests. Try again in a few minutes."
        offline() -> "Check your internet connection and try again."
        else -> "Couldn’t load videos from YouTube."
    }

    private companion object {
        // VideoFeeds.getTasteBasedVideos mixes six watch-history entries in each request.
        const val SEEDS_PER_PAGE = 6
    }
}
