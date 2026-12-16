package com.clma.app.ui.components.webview

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebRequestTest {
    @Test fun emptyTargetNeverLoadsAndBlankCurrentAlwaysLoads() {
        assertFalse(needsUrlLoad("", null) { true })
        assertTrue(needsUrlLoad(" ", " ") { false })
        assertTrue(needsUrlLoad("x", null) { false })
        assertTrue(needsUrlLoad("x", "y") { false })
        assertFalse(needsUrlLoad("x", "x") { false })
        assertTrue(needsUrlLoad("x", "x") { true })
    }
}
