package com.clma.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LauncherIconManifestTest {
    @Test
    fun allIconVariantsUseTheSameActivityAndOnlyF1StartsEnabled() {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val aliases = document.getElementsByTagName("activity-alias")
        val launcherAliases = (0 until aliases.length).map { aliases.item(it) as Element }
            .filter { it.getAttribute("android:name").startsWith("me.rerere.rikkahub.Launcher_") }
        assertEquals(AppIconStyle.entries.map { it.aliasName }.toSet() + LEGACY_RING_ALIAS,
            launcherAliases.map { it.getAttribute("android:name") }.toSet())
        assertEquals(AppIconStyle.entries.size + 1, launcherAliases.size)
        assertEquals(listOf(AppIconStyle.DEFAULT.aliasName), launcherAliases
            .filter { it.getAttribute("android:enabled") == "true" }
            .map { it.getAttribute("android:name") })
        assertEquals("me.rerere.rikkahub.Launcher_Default", AppIconStyle.DEFAULT.aliasName)
        val legacyRing = launcherAliases.single { it.getAttribute("android:name") == LEGACY_RING_ALIAS }
        assertEquals("false", legacyRing.getAttribute("android:enabled"))
        assertEquals("@mipmap/ic_launcher_clma", legacyRing.getAttribute("android:icon"))
        assertTrue(AppIconStyle.entries.none { it.aliasName == LEGACY_RING_ALIAS })
        launcherAliases.forEach { alias ->
            assertEquals(".RouteActivity", alias.getAttribute("android:targetActivity"))
            val name = alias.getAttribute("android:icon").removePrefix("@mipmap/")
            assertTrue(File("src/main/res/mipmap-anydpi-v26/$name.xml").isFile)
        }
    }
}
