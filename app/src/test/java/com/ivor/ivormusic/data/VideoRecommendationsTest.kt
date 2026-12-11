package com.ivor.ivormusic.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoRecommendationsTest {
    private fun video(id: String, title: String = id, channel: String = id) =
        VideoItem(id, title, channel, channelId = channel, thumbnailUrl = null, duration = 120, viewCount = "")

    private val current = video("one", "Opening song", "Artist")
    private val sameArtist = video("two", "Encore", "Artist")
    private val fromYouTube = video("three", "Concert highlights", "Festival")
    private val subscriberPick = video("four", "New single", "Band")
    private val homePick = video("five", "Live at the Apollo", "Stage")

    @Test fun explicitOrganicUpNextWinsEvenWhenItIsFurtherDownThePage() {
        assertEquals(fromYouTube, selectNextVideo(current, listOf(sameArtist, fromYouTube), fromYouTube.videoId))
    }

    @Test fun fallbackPrefersAFamiliarRelatedCardAndKeepsYouTubesOrderAmongTies() {
        val anotherFromBand = video("six", "Concert clip", "Band")
        val related = listOf(fromYouTube, anotherFromBand, sameArtist)
        assertEquals(anotherFromBand, selectNextVideo(current, related, null, subscriptions = listOf(subscriberPick)))
        assertEquals(sameArtist, selectNextVideo(current, related, null))
        assertEquals(fromYouTube, selectNextVideo(current, related, null, home = listOf(fromYouTube)))
    }

    @Test fun aPersonalFeedOutranksAnUnconfirmedSidebarPick() {
        assertEquals(subscriberPick, selectNextVideo(current, listOf(fromYouTube), null, subscriptions = listOf(subscriberPick)))
        assertEquals(homePick, selectNextVideo(current, listOf(fromYouTube), null, home = listOf(homePick)))
        assertEquals(fromYouTube, selectNextVideo(current, listOf(fromYouTube), null))
    }

    @Test fun useLoadedSubscriptionsThenHomeWhenTheWatchPageHasNoEligibleVideo() {
        val offer = video("seven", "#ad – buy now")
        val related = listOf(current, sameArtist, offer, fromYouTube.copy(access = VideoAccess.PAID))
        val skipped = setOf(sameArtist.videoId)
        assertEquals(subscriberPick, selectNextVideo(current, related, offer.videoId, listOf(subscriberPick), listOf(homePick), skipped))
        assertEquals(homePick, selectNextVideo(current, related, offer.videoId, emptyList(), listOf(homePick), skipped))
        assertNull(selectNextVideo(current, related, offer.videoId, excludedIds = skipped))
    }

    @Test fun unsolicitedCryptoIsSkippedAcrossSourcesButAnIntentionalTopicOrSubscriptionCanContinue() {
        val crypto = video("eight", "Bitcoin mining explained", "Economics")
        val giveaway = video("nine", "Bitcoin giveaway", "Economics")
        assertEquals(fromYouTube, selectNextVideo(current, listOf(crypto, fromYouTube), crypto.videoId))
        assertNull(selectNextVideo(current, emptyList(), null, home = listOf(crypto, giveaway)))
        assertEquals(crypto, selectNextVideo(video("ten", "How Bitcoin works"), listOf(crypto), crypto.videoId))
        assertEquals(crypto, selectNextVideo(current, listOf(giveaway, crypto), giveaway.videoId, listOf(crypto)))
    }

    @Test fun unavailableTargetAndShortsDoNotBecomeStandaloneTransport() {
        assertNull(selectNextVideo(current, listOf(sameArtist.copy(isShort = true)), fromYouTube.videoId))
    }

    @Test fun ordinaryFinanceAndCryptographyRemainEligible() {
        for (title in listOf("Interest rates explained", "The history of cryptography", "Music from the Ad Astra soundtrack")) {
            val organic = video("eleven", title)
            assertEquals(organic, selectNextVideo(current, listOf(organic), organic.videoId))
        }
    }

    @Test fun genericHomeDropsEarlierHomeSuggestionsAndKeepsSubscriptions() {
        val owner = PlaybackProfile("active", ProfileKind.YOUTUBE)
        val feeds = PlaybackRecommendationFeeds(owner, subscriptions = listOf(subscriberPick))
        val personalized = VideoFeedPage(listOf(homePick), isPersonalizedHome = true)
        val loaded = requireNotNull(feeds.withHomePage(owner, personalized))
        assertEquals(listOf(homePick), loaded.home)

        val generic = VideoFeedPage(listOf(fromYouTube))
        assertEquals(feeds, loaded.withHomePage(owner, generic))
    }

    @Test fun lateHomeResponseCannotSupplyAnotherProfilesAutoplay() {
        val owner = PlaybackProfile("second", ProfileKind.LOCAL)
        val active = PlaybackRecommendationFeeds(owner, home = listOf(homePick))
        val late = VideoFeedPage(listOf(fromYouTube), isPersonalizedHome = true)
        assertNull(active.withHomePage(PlaybackProfile("first", ProfileKind.YOUTUBE), late))
        assertNull(active.withHomePage(PlaybackProfile("second", ProfileKind.YOUTUBE), late))
    }
}
