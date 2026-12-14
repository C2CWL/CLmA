package com.clma.app.ui.pages.setting

import com.clma.app.R
import com.clma.app.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsHubCatalogTest {
    @Test
    fun `chat settings link to the shared translator`() {
        val chat = settingsHubSections.single { it.id == SettingsHubSectionId.CHAT }
        assertTrue(SettingsHubItemId.TRANSLATION in chat.items)
        assertEquals(
            Screen.Translator,
            settingsHubItems.getValue(SettingsHubItemId.TRANSLATION).route,
        )
        assertTrue(
            settingsSearchIndex(developerMode = false).any { it.route == Screen.Translator },
        )
    }

    @Test
    fun `retired mode has no entry on the hub or in search`() {
        assertTrue(settingsHubHomeItems.isEmpty())
        assertTrue(settingsHubSearchRows().none { it.first.route?.javaClass?.simpleName == "SettingBotMode" })
    }

    @Test
    fun `every setting appears exactly once in the hub`() {
        val ids = settingsHubHomeItems + settingsHubSections.flatMap { it.items }
        assertEquals(SettingsHubItemId.entries.toSet(), ids.toSet())
        assertEquals(ids.size, ids.distinct().size)
        assertEquals(ids.toSet(), settingsHubItems.keys)
    }

    @Test
    fun `hub has exactly six sections`() {
        assertEquals(6, settingsHubSections.size)
        assertEquals(
            setOf(
                SettingsHubSectionId.MODELS,
                SettingsHubSectionId.CHAT,
                SettingsHubSectionId.AGENT,
                SettingsHubSectionId.DEVICE,
                SettingsHubSectionId.APPEARANCE,
                SettingsHubSectionId.DATA,
            ),
            settingsHubSections.map { it.id }.toSet(),
        )
    }

    @Test
    fun `every category has its own destination and description`() {
        val routes = settingsHubSections.map { it.route }
        assertEquals(settingsHubSections.size, routes.distinct().size)
        settingsHubSections.forEach { section ->
            assertEquals(section.id, section.route.sectionId)
            assertTrue(section.descriptionRes != 0)
        }
    }

    @Test
    fun `only MCP is offered in settings instead of the retired account connector`() {
        assertTrue(settingsHubSearchRows().none { it.first.route == Screen.SettingConnectors })
        assertTrue(settingsHubItems.values.any { it.route == Screen.SettingMcp })
        val agent = settingsHubSections.single { it.id == SettingsHubSectionId.AGENT }
        assertTrue(agent.items.contains(SettingsHubItemId.WORKFLOWS))
        assertTrue(agent.items.contains(SettingsHubItemId.SCHEDULED))
    }

    @Test
    fun `web server and notification access live under environment`() {
        val device = settingsHubSections.single { it.id == SettingsHubSectionId.DEVICE }
        assertTrue(device.items.contains(SettingsHubItemId.WEB))
        assertTrue(device.items.contains(SettingsHubItemId.NOTIF_ACCESS))
        assertTrue(device.items.contains(SettingsHubItemId.TERMUX))
    }

    @Test
    fun `edge bar and message notifications stay under appearance`() {
        val appearance = settingsHubSections.single { it.id == SettingsHubSectionId.APPEARANCE }
        assertTrue(appearance.items.contains(SettingsHubItemId.FLOATING_BALL))
        assertTrue(appearance.items.contains(SettingsHubItemId.NOTIF_PREFS))
    }

    @Test
    fun `chat processing groups runtime input and translation in order`() {
        val chat = settingsHubSections.single { it.id == SettingsHubSectionId.CHAT }
        val processing = chat.itemGroups().single { it.first == R.string.setting_hub_subsection_chat_processing }
        assertEquals(listOf(SettingsHubItemId.RUNTIME, SettingsHubItemId.INPUT, SettingsHubItemId.TRANSLATION), processing.second)
    }

    @Test
    fun `appearance groups existing entries by purpose without extra destinations`() {
        val groups = settingsHubSections.single { it.id == SettingsHubSectionId.APPEARANCE }.itemGroups()
        assertEquals(listOf(
            R.string.setting_hub_subsection_theme_typography to listOf(SettingsHubItemId.VISUAL_STYLE, SettingsHubItemId.COLOR_MODE, SettingsHubItemId.FONTS),
            R.string.setting_hub_subsection_chat_interface to listOf(SettingsHubItemId.CHAT_LAYOUT, SettingsHubItemId.CHAT_BUBBLE, SettingsHubItemId.MESSAGE_DISPLAY),
            R.string.setting_hub_subsection_notifications_overlay to listOf(SettingsHubItemId.NOTIF_PREFS, SettingsHubItemId.FLOATING_BALL),
        ), groups)
    }

    @Test
    fun `every section has labeled groups covering its original entries`() {
        settingsHubSections.forEach { section ->
            val groups = section.itemGroups()
            assertTrue(groups.size >= 2)
            assertTrue(groups.all { (title, rows) -> title != null && rows.isNotEmpty() })
            assertEquals(section.items, groups.flatMap { it.second })
        }
    }

    @Test
    fun `data distinguishes storage diagnostics and about`() {
        val data = settingsHubSections.single { it.id == SettingsHubSectionId.DATA }
        assertEquals(
            listOf(
                R.string.setting_hub_subsection_data to listOf(SettingsHubItemId.BACKUP, SettingsHubItemId.FILES, SettingsHubItemId.SECRETS),
                R.string.setting_hub_subsection_diagnostics to listOf(SettingsHubItemId.DOCTOR, SettingsHubItemId.LOGS),
                R.string.setting_hub_subsection_about to listOf(SettingsHubItemId.ABOUT, SettingsHubItemId.SHARE),
            ),
            data.itemGroups(),
        )
    }
}
