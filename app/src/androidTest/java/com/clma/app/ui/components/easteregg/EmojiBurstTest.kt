package com.clma.app.ui.components.easteregg

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

class EmojiBurstTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun idleHostShowsNoParticlesAndBurstCanRestartAfterFinishing() {
        val emoji = "🎉"
        val particleCount = 12
        var burst: (Offset) -> Unit = {}
        compose.mainClock.autoAdvance = false
        compose.setContent {
            EmojiBurstHost(
                modifier = Modifier.size(200.dp),
                emojiOptions = listOf(emoji),
                burstCount = particleCount,
            ) { onBurst ->
                burst = onBurst
                Box(Modifier.size(200.dp))
            }
        }
        val particles = compose.onAllNodesWithText(emoji, useUnmergedTree = true)
        compose.mainClock.advanceTimeByFrame()
        particles.assertCountEquals(0)

        compose.runOnIdle { burst(Offset(100f, 100f)) }
        compose.mainClock.advanceTimeBy(160)
        particles.assertCountEquals(particleCount)

        compose.mainClock.advanceTimeBy(30_000)
        particles.assertCountEquals(0)

        compose.runOnIdle { burst(Offset(100f, 100f)) }
        compose.mainClock.advanceTimeBy(160)
        particles.assertCountEquals(particleCount)
    }
}
