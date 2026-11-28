package com.ivor.ivormusic.ui.video

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivor.ivormusic.data.VideoChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlayerChapterScrubTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun draggingAcrossChaptersPreviewsTheirTitlesBeforeSeekingEvenWithoutFrames() {
        val seeks = mutableListOf<Float>()
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    PlayerSeekBar(
                        mediaId = "chapter-test",
                        progress = 0f,
                        onSeek = { seeks.add(it) },
                        modifier = Modifier.width(300.dp).testTag("timeline"),
                        chapters = listOf(
                            VideoChapter("Opening", 0),
                            VideoChapter("Middle", 30_000),
                            VideoChapter("Credits", 70_000),
                        ),
                        durationMs = 100_000,
                    )
                }
            }
        }

        val timeline = compose.onNodeWithTag("timeline")
        timeline.performTouchInput {
            down(Offset(width * 0.1f, centerY))
            moveTo(Offset(width * 0.5f, centerY))
        }
        compose.onNodeWithText("Middle").assertIsDisplayed()
        timeline.performTouchInput { moveTo(Offset(width * 0.85f, centerY)) }
        compose.onNodeWithText("Credits").assertIsDisplayed()
        timeline.performTouchInput { moveTo(Offset(width * 0.2f, centerY)) }
        compose.onNodeWithText("Opening").assertIsDisplayed()
        compose.runOnIdle { assertTrue(seeks.isEmpty()) }

        timeline.performTouchInput { up() }
        compose.onNodeWithText("Opening").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, seeks.size) }
    }
}
