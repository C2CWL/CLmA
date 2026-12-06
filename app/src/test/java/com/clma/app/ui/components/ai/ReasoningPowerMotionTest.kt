package com.clma.app.ui.components.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class ReasoningPowerMotionTest {
    @Test fun popupStaysOnscreenEvenWhenTheWindowIsTight() {
        assertEquals(10, fitPowerPopupAxis(-40, 400, 320, 10))
        assertEquals(70, fitPowerPopupAxis(300, 400, 320, 10))
        assertEquals(3, fitPowerPopupAxis(-20, 326, 320, 10))
        assertEquals(0, fitPowerPopupAxis(90, 100, 120, 10))
    }
}
