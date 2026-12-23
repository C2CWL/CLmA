package com.clma.app.ui.pages.chat

import com.clma.app.data.datastore.DrawerAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DrawerFrostTest {
    @Test
    fun `flat fallback without a photo, blur support or transparency`() {
        assertNull(drawerFrostedPlateSpec(false, 35, DrawerAppearance()))
        assertNull(drawerFrostedPlateSpec(true, 30, DrawerAppearance()))
        assertNull(drawerFrostedPlateSpec(true, 35, DrawerAppearance(opacity = 1f)))
    }

    @Test
    fun `single panel tint preserves the drawer blur radius and respects the slider`() {
        val panel = drawerFrostedPlateSpec(true, 31, DrawerAppearance())!!
        assertEquals(0.84f, panel.tintAlpha, 0f)
        assertEquals(24f, panel.blurRadiusDp, 0f)
        val custom = drawerFrostedPlateSpec(true, 35, DrawerAppearance(opacity = 0.95f))!!
        assertEquals(0.95f, custom.tintAlpha, 0f)
    }

    @Test
    fun `invalid imported values cannot make the panel transparent`() {
        assertEquals(0.76f, DrawerAppearance(opacity = -1f).panelOpacity, 0f)
        assertEquals(1f, DrawerAppearance(opacity = 2f).panelOpacity, 0f)
        assertEquals(0.84f, DrawerAppearance(opacity = Float.NaN).panelOpacity, 0f)
    }
}
