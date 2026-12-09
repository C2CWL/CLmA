package com.clma.app.ui.components.ai

import com.clma.ai.core.ReasoningLevel
import com.clma.app.data.datastore.ReasoningRailFx
import com.clma.app.data.datastore.ReasoningRailMotion
import com.clma.app.data.datastore.ReasoningRailPalette
import com.clma.app.data.datastore.ReasoningRailParticle
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ReasoningRailEffectsTest {
    @Test
    fun energyRisesWithLevelAndOffIsDark() {
        assertEquals(0f, railEnergyOf(ReasoningLevel.OFF), 0f)
        assertEquals(1f, railEnergyOf(ReasoningLevel.MAX), 0f)
        val manual = listOf(ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH, ReasoningLevel.XHIGH, ReasoningLevel.MAX)
        manual.zipWithNext().forEach { (a, b) -> assertTrue(railEnergyOf(a) < railEnergyOf(b)) }
    }

    @Test
    fun energyInterpolatesBetweenSupportedStops() {
        val levels = listOf(ReasoningLevel.OFF, ReasoningLevel.HIGH, ReasoningLevel.MAX)
        assertEquals(.35f, railEnergyAt(levels, .5f), 1e-4f)
        assertEquals(1f, railEnergyAt(levels, 9f), 0f)
        assertEquals(0f, railEnergyAt(levels, Float.NaN), 0f)
        assertEquals(0f, railEnergyAt(emptyList(), 1f), 0f)
    }

    @Test
    fun particlesAndSpeedGrowWithEnergy() {
        assertEquals(0, railParticleCount(0f))
        assertEquals(3, railParticleCount(.02f))
        assertEquals(RAIL_MAX_PARTICLES, railParticleCount(1f))
        assertEquals(0, railParticleCount(Float.NaN))
        assertTrue(railParticleCount(.5f) < railParticleCount(.9f))
        assertTrue(railSpeedFor(1f) > railSpeedFor(.25f))
    }

    @Test
    fun stopsSpanTheTrackAndMirrorInRtl() {
        assertEquals(20f, railStopX(0f, 7, 320f, 20f, false), 0f)
        assertEquals(300f, railStopX(6f, 7, 320f, 20f, false), 0f)
        assertEquals(300f, railStopX(0f, 7, 320f, 20f, true), 0f)
        assertEquals(3f, railPositionAt(160f, 7, 320f, 20f, false)!!, 1e-4f)
        assertEquals(6f, railPositionAt(1000f, 7, 320f, 20f, false)!!, 0f)
        assertEquals(6f, railPositionAt(0f, 7, 320f, 20f, true)!!, 0f)
        assertNull(railPositionAt(Float.NaN, 7, 320f, 20f, false))
        // Round trip: every stop maps back to itself.
        repeat(7) { assertEquals(it.toFloat(), railPositionAt(railStopX(it.toFloat(), 7, 320f, 20f, false), 7, 320f, 20f, false)!!, 1e-4f) }
    }

    @Test
    fun hashIsStableAndInRange() {
        repeat(40) { i ->
            val v = railHash(i, 3)
            assertTrue(v in 0f..1f)
            assertEquals(v, railHash(i, 3), 0f)
        }
        assertNotEquals(railHash(1, 1), railHash(2, 1))
    }

    @Test
    fun shuffleNeverPicksStill() {
        val r = Random(7)
        repeat(50) { assertNotEquals(ReasoningRailMotion.NONE, railShuffled(r).motion) }
    }

    @Test
    fun paletteHeadMovesFromStartToEnd() {
        ReasoningRailPalette.entries.forEach { p ->
            val c = railColors(p, androidx.compose.ui.graphics.Color(0xFF6750A4), dark = false)
            assertClose(c.start, c.at(0f))
            assertClose(c.end, c.at(1f))
        }
    }

    @Test
    fun oldSettingsReadBackAsDefaultAndNamesAreStable() {
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(ReasoningRailFx(), json.decodeFromString(ReasoningRailFx.serializer(), "{}"))
        val fx = ReasoningRailFx(ReasoningRailMotion.THRUST, ReasoningRailParticle.ROCKET_FLAME, ReasoningRailPalette.EMBER, true)
        val text = json.encodeToString(ReasoningRailFx.serializer(), fx)
        assertTrue(text.contains("\"rocket_flame\"") && text.contains("\"thrust\"") && text.contains("\"ember\""))
        assertEquals(fx, json.decodeFromString(ReasoningRailFx.serializer(), text))
    }

    private fun assertClose(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color) {
        assertEquals(a.red, b.red, .01f); assertEquals(a.green, b.green, .01f)
        assertEquals(a.blue, b.blue, .01f); assertEquals(a.alpha, b.alpha, .01f)
    }
}
