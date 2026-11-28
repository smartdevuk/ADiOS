package com.ivor.ivormusic.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavBarScrubTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun scrollStartingOnLibraryCancelsItsClickButTapAndSidewaysDragStillSelectIt() {
        val selected = mutableListOf<Int>()
        compose.setContent {
            val scrub = rememberNavBarScrubState(listOf(0, 1), {}, { selected.add(it) })
            Row(Modifier.navBarScrub(scrub).testTag("navigation")) {
                for (id in 0..1) {
                    Box(Modifier.size(100.dp, 64.dp).navBarScrubItem(scrub, id).clickable { selected.add(id) })
                }
            }
        }
        val bar = compose.onNodeWithTag("navigation")
        bar.performTouchInput {
            down(Offset(width * 0.75f, height * 0.85f))
            moveTo(Offset(width * 0.68f, height * 0.35f))
            up()
        }
        compose.runOnIdle { assertTrue(selected.isEmpty()) }
        bar.performTouchInput {
            down(Offset(width * 0.75f, centerY))
            up()
        }
        bar.performTouchInput {
            down(Offset(width * 0.25f, centerY))
            moveTo(Offset(width * 0.75f, centerY))
            up()
        }
        compose.runOnIdle { assertEquals(listOf(1, 1), selected) }
    }
}
