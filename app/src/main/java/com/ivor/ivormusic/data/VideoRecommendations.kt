package com.ivor.ivormusic.data

private val cryptoTopic = Regex(
    """\b(?:crypto(?:currenc(?:y|ies))?|bitcoin|btc|ethereum|solana|xrp|dogecoin|altcoins?|memecoins?|nfts?|blockchain)\b""",
    RegexOption.IGNORE_CASE,
)
private val promotion = Regex(
    """#(?:ad|sponsored)\b|\[(?:ad|sponsored|advertisement)]|^(?:ad|sponsored|advertisement)\s*[:|–—-]|""" +
        """\b(?:paid promotion|buy now|shop now|limited[- ]time offer|use (?:my |our )?(?:promo|discount) code|guaranteed returns?|double your (?:money|bitcoin|btc|crypto))\b""",
    RegexOption.IGNORE_CASE,
)
private val cryptoOffer = Regex(
    """\b(?:giveaways?|airdrop|presale|claim (?:your|free)|send .*? (?:receive|get back))\b""",
    RegexOption.IGNORE_CASE,
)

/**
 * Select the next standalone video from the viewer's filtered watch page
 * and loaded feeds. Explicit playlists and playback history have their own
 * transport order and do not pass through these discovery filters.
 */
internal fun selectNextVideo(
    current: VideoItem,
    related: List<VideoItem>,
    autoplayVideoId: String?,
    subscriptions: List<VideoItem> = emptyList(),
    home: List<VideoItem> = emptyList(),
    excludedIds: Set<String> = emptySet(),
): VideoItem? {
    val subscriptionVideos = subscriptions.mapTo(HashSet()) { it.videoId }
    val subscriptionChannels = subscriptions.mapNotNullTo(HashSet()) { it.channelId?.takeIf(String::isNotBlank) }
    val currentIsCrypto = cryptoTopic.containsMatchIn(current.title) || cryptoTopic.containsMatchIn(current.channelName)

    fun fromSubscription(video: VideoItem) =
        video.videoId in subscriptionVideos || video.channelId in subscriptionChannels

    fun eligible(video: VideoItem): Boolean {
        if (video.videoId.isBlank() || video.videoId == current.videoId || video.videoId in excludedIds ||
            video.title.isBlank() || video.access != null || video.isShort || promotion.containsMatchIn(video.title)
        ) return false

        val isCrypto = cryptoTopic.containsMatchIn(video.title) || cryptoTopic.containsMatchIn(video.channelName)
        return !isCrypto || ((currentIsCrypto || fromSubscription(video)) && !cryptoOffer.containsMatchIn(video.title))
    }

    val candidates = related.filter(::eligible)
    // A bare endpoint cannot establish that the target is a playable,
    // organic recommendation. Match it against a parsed watch-page row.
    candidates.firstOrNull { it.videoId == autoplayVideoId }?.let { return it }
    val homeIds = home.mapTo(HashSet()) { it.videoId }
    return candidates.firstOrNull {
        (current.channelId != null && current.channelId == it.channelId) ||
            fromSubscription(it) || it.videoId in homeIds
    } ?: subscriptions.firstOrNull(::eligible) ?: home.firstOrNull(::eligible) ?: candidates.firstOrNull()
}
