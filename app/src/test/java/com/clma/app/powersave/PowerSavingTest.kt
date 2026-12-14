package com.clma.app.powersave

import com.clma.app.data.datastore.StreamingPace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerSavingTest {
    @Test fun `manual switch alone turns it on`() {
        assertTrue(effectivePowerSaving(manual = true, followSystem = false, systemSaverOn = false))
        assertTrue(effectivePowerSaving(manual = true, followSystem = true, systemSaverOn = false))
    }

    @Test fun `system battery saver turns it on only when following`() {
        assertTrue(effectivePowerSaving(manual = false, followSystem = true, systemSaverOn = true))
        assertFalse(effectivePowerSaving(manual = false, followSystem = false, systemSaverOn = true))
    }

    @Test fun `everything off stays off`() {
        assertFalse(effectivePowerSaving(manual = false, followSystem = true, systemSaverOn = false))
        assertFalse(effectivePowerSaving(manual = false, followSystem = false, systemSaverOn = false))
    }

    @Test fun `streaming pace is saver while saving and untouched otherwise`() {
        StreamingPace.entries.forEach {
            assertEquals(StreamingPace.SAVER, effectiveStreamingPace(it, powerSaving = true))
            assertEquals(it, effectiveStreamingPace(it, powerSaving = false))
        }
    }

    @Test fun `blur is capped below Android 12 only while saving`() {
        assertEquals(30, blurSdkInt(34, powerSaving = true))
        assertEquals(28, blurSdkInt(28, powerSaving = true))
        assertEquals(34, blurSdkInt(34, powerSaving = false))
    }
}
