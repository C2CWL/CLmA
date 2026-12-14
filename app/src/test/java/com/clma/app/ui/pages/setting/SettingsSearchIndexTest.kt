package com.clma.app.ui.pages.setting

import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.ProviderCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchIndexTest {

    @Test
    fun `per-model compaction is searchable in Chinese and English`() {
        val entries = settingsSearchIndex(developerMode = false)
        val entry = entries.single { it.titleRes == R.string.model_compaction_settings }
        assertEquals(SettingsDetailSection.COMPACTION.route, entry.route)
        assertTrue(entry in rankSettingsSearch("按模型设置压缩", entries, SettingsSearchTestStrings.chinese))
        assertTrue(entry in rankSettingsSearch("summary output target", entries, SettingsSearchTestStrings.english))
    }

    @Test
    fun `every detail section has a searchable destination under its old page`() {
        val entries = settingsSearchIndex(developerMode = false)
        SettingsDetailSection.entries.forEach { section ->
            val parent = entries.single { it.route == section.parent && it.breadcrumbRes.isEmpty() }
            val destination = entries.single { it.route == section.route && it.titleRes == section.titleRes }
            assertEquals(listOf(parent.titleRes), destination.breadcrumbRes)
        }
    }

    @Test
    fun `each provider category is searchable under its parent page`() {
        val entries = settingsSearchIndex(developerMode = false)
        val providers = entries.single { it.route == Screen.SettingProvider && it.breadcrumbRes.isEmpty() }
        ProviderCategory.entries.forEach { category ->
            val entry = entries.single { it.route == Screen.SettingProviderGroup(category.name) }
            assertEquals(category.titleRes, entry.titleRes)
            assertEquals(listOf(providers.titleRes), entry.breadcrumbRes)
        }
    }

    @Test
    fun `no duplicate hub routes with developer mode off`() {
        val hubs = settingsSearchIndex(developerMode = false).filter { it.parentTitleRes == null }
        val routes = hubs.map { it.route }
        assertEquals(routes.size, routes.distinct().size)
    }

    @Test
    fun `no duplicate hub routes with developer mode on`() {
        val hubs = settingsSearchIndex(developerMode = true).filter { it.parentTitleRes == null }
        val routes = hubs.map { it.route }
        assertEquals(routes.size, routes.distinct().size)
    }

    @Test
    fun `nested uniqueness is route title and parent`() {
        val keys = settingsSearchIndex(developerMode = true).map {
            Triple(it.route, it.titleRes, it.parentTitleRes)
        }
        assertEquals(keys.size, keys.distinct().size)
    }

    @Test
    fun `every entry has non-zero resource ids`() {
        val entries = settingsSearchIndex(developerMode = true)
        entries.forEach { entry ->
            assertTrue("titleRes must be non-zero for ${entry.route}", entry.titleRes != 0)
            assertTrue("groupRes must be non-zero for ${entry.route}", entry.groupRes != 0)
            entry.descriptionRes?.let {
                assertTrue("descriptionRes must be non-zero for ${entry.route}", it != 0)
            }
            entry.parentTitleRes?.let {
                assertTrue("parentTitleRes must be non-zero for ${entry.route}", it != 0)
            }
        }
    }

    @Test
    fun `developer row only present when the flag is set`() {
        val withoutDeveloper = settingsSearchIndex(developerMode = false)
        val withDeveloper = settingsSearchIndex(developerMode = true)

        assertFalse(withoutDeveloper.any { it.route == Screen.Developer })
        assertTrue(withDeveloper.any { it.route == Screen.Developer })
        assertEquals(withoutDeveloper.size + 1, withDeveloper.size)
    }

    @Test
    fun `every row belongs to a known hub group`() {
        val groups = settingsHubSections.map { it.titleRes }.toSet() + R.string.settings
        settingsSearchIndex(developerMode = true).forEach { entry ->
            assertTrue("unexpected group for ${entry.route}", groups.contains(entry.groupRes))
        }
    }

    @Test
    fun `search-only aliases are non-zero`() {
        settingsSearchIndex(developerMode = false).forEach { entry ->
            entry.altTitles.forEach { alias ->
                assertTrue("alias must be non-zero for ${entry.route}", alias != 0)
            }
        }
    }

    @Test
    fun `the colour mode page answers to the colour-mode alias`() {
        val entry = settingsSearchIndex(developerMode = false)
            .single { it.route == Screen.SettingColorMode && it.parentTitleRes == null }
        assertTrue(entry.altTitles.contains(R.string.setting_page_color_mode))
    }

    @Test
    fun `message display search hits open their own child pages`() {
        val nested = settingsSearchIndex(developerMode = false)
            .filter { (it.route as? Screen.SettingsDetail)?.section?.parent == Screen.SettingPreferencesUI }
        assertTrue(nested.size > 10)
        nested.forEach { entry ->
            assertEquals(R.string.setting_hub_message_display, entry.breadcrumbRes.first())
        }
        assertFalse(nested.any { it.titleRes == R.string.setting_display_page_popup_menu_style_title })
    }

    @Test
    fun `moved rows follow their new pages`() {
        val entries = settingsSearchIndex(developerMode = false)
        fun routeOf(title: Int) = entries.single { it.titleRes == title && it.parentTitleRes != null }.route
        assertEquals(SettingsDetailSection.INTERFACE_EFFECTS.route, routeOf(R.string.setting_display_page_popup_menu_style_title))
        assertEquals(SettingsDetailSection.THINKING_TOOLS.route, routeOf(R.string.setting_display_page_loading_indicator_style_title))
        assertEquals(SettingsDetailSection.CONVERSATION_INPUT.route, routeOf(R.string.setting_display_page_enable_blur_effect_title))
        assertEquals(SettingsDetailSection.STARTUP_IDENTITY.route, routeOf(R.string.setting_startup_motion_title))
        assertEquals(SettingsDetailSection.APP_ICON.route, routeOf(R.string.setting_display_page_app_icon_title))
        assertEquals(Screen.SettingColorMode, routeOf(R.string.setting_display_page_amoled_dark_mode_title))
        assertEquals(Screen.SettingFonts, routeOf(R.string.setting_display_page_ui_font_scale_title))
        assertEquals(Screen.SettingChatLayout, routeOf(R.string.setting_display_page_clean_layout_title))
        assertEquals(Screen.SettingChatBubble, routeOf(R.string.chat_bubble_mode))
        assertEquals(Screen.SettingChatBubble, routeOf(R.string.chat_bubble_background))
        assertEquals(SettingsDetailSection.FEEDBACK.route, routeOf(R.string.error_auto_dismiss_title))
        assertEquals(SettingsDetailSection.RUNTIME_LIMITS.route, routeOf(R.string.setting_model_page_turn_budget))
        assertEquals(SettingsDetailSection.RUNTIME_LIMITS.route, routeOf(R.string.setting_model_page_max_tool_steps))
        assertEquals(SettingsDetailSection.COMPACTION.route, routeOf(R.string.setting_model_page_enable_auto_compaction))
        assertEquals(SettingsDetailSection.RUNTIME_LIMITS.route, routeOf(R.string.setting_display_page_parse_text_tool_calls_title))
    }

    @Test
    fun `retired Bot settings have no search results`() {
        val retired = setOf("SettingBotMode", "BotSettings", "BotFeedback")
        assertFalse(settingsSearchIndex(developerMode = true).any { it.route.javaClass.simpleName in retired })
    }

    @Test
    fun `hub rows match the hub catalog`() {
        val hubRoutes = settingsSearchIndex(developerMode = false)
            .filter { it.parentTitleRes == null }
            .map { it.route }
            .toSet()
        val catalogRoutes = settingsHubSearchRows().mapNotNull { it.first.route }.toSet()
        assertEquals(catalogRoutes, hubRoutes)
    }

    @Test
    fun `home entries and six hub groups own every setting exactly once`() {
        assertEquals(6, settingsHubSections.size)
        val items = settingsHubHomeItems + settingsHubSections.flatMap { it.items }
        assertEquals(SettingsHubItemId.entries.toSet(), items.toSet())
        assertEquals(items.size, items.distinct().size)
    }

    @Test
    fun `assistant and context live together while secrets and logs belong to data`() {
        fun groupOf(id: SettingsHubItemId) = settingsHubSections.single { id in it.items }.id
        assertEquals(SettingsHubSectionId.CHAT, groupOf(SettingsHubItemId.ASSISTANT))
        assertEquals(SettingsHubSectionId.CHAT, groupOf(SettingsHubItemId.RUNTIME))
        assertEquals(SettingsHubSectionId.DATA, groupOf(SettingsHubItemId.SECRETS))
        assertEquals(SettingsHubSectionId.DATA, groupOf(SettingsHubItemId.LOGS))
        assertEquals(SettingsHubSectionId.AGENT, groupOf(SettingsHubItemId.WORKFLOWS))
        assertEquals(SettingsHubSectionId.DEVICE, groupOf(SettingsHubItemId.WEB))
    }

    @Test
    fun `network sits in the environment group`() {
        val entry = settingsSearchIndex(developerMode = false)
            .single { it.route == Screen.SettingPreferencesNetwork && it.parentTitleRes == null }
        assertEquals(R.string.setting_hub_group_device, entry.groupRes)
    }

    @Test
    fun `compress model and prompt resolve to runtime`() {
        assertEquals(
            SettingsDetailSection.COMPACTION.route,
            settingsSearchIndex(developerMode = false)
                .single { it.titleRes == R.string.setting_model_page_compress_model }.route,
        )
        assertEquals(
            SettingsDetailSection.COMPACTION.route,
            settingsSearchIndex(developerMode = false)
                .single { it.titleRes == R.string.setting_model_page_prompt_compress }.route,
        )
    }

    @Test
    fun `hub rows have no parent title`() {
        settingsSearchIndex(developerMode = false)
            .filter { it.parentTitleRes == null }
            .forEach { entry ->
                assertNull(entry.parentTitleRes)
            }
    }

    @Test
    fun `edge bar nested colour is indexed`() {
        val entry = settingsSearchIndex(developerMode = false).single {
            it.route == Screen.SettingFloatingBall &&
                it.titleRes == R.string.setting_floating_ball_color_title
        }
        assertNotNull(entry.parentTitleRes)
        // Nested rows name their parent by the hub row the user tapped.
        assertEquals(R.string.setting_page_floating_ball, entry.parentTitleRes)
    }

    @Test
    fun `breadcrumbs and aliases are non-zero`() {
        settingsSearchIndex(developerMode = true).forEach { entry ->
            entry.breadcrumbRes.forEach { assertTrue("breadcrumb id must be non-zero for ${entry.route}", it != 0) }
        }
    }

    @Test
    fun `former extension pages are hub rows that answer to the old page name`() {
        val entries = settingsSearchIndex(developerMode = false)
        listOf(Screen.Workspaces, Screen.QuickMessages, Screen.Prompts(), Screen.Skills).forEach { route ->
            val page = entries.single { it.route == route && it.parentTitleRes == null }
            assertTrue("alias of $route", page.altTitles.contains(R.string.setting_page_extensions))
        }
    }

    @Test
    fun `tab rows carry the tab route and the tab in their path`() {
        val entries = settingsSearchIndex(developerMode = false)
        val s3Bucket = entries.single { it.titleRes == R.string.backup_page_s3_bucket }
        assertEquals(Screen.Backup(initialTab = 2), s3Bucket.route)
        assertEquals(R.string.backup_page_s3_backup, s3Bucket.parentTitleRes)
        // The same title in two tabs stays two rows.
        assertEquals(3, entries.count { it.titleRes == R.string.backup_page_backup_items })
    }

    @Test
    fun `renamed hub pages answer to their former names`() {
        val entries = settingsSearchIndex(developerMode = false).filter { it.parentTitleRes == null }
        fun aliases(route: Screen) = entries.single { it.route == route }.altTitles
        assertTrue(aliases(Screen.SettingPreferencesTheme).contains(R.string.setting_page_preferences_theme))
        assertTrue(aliases(Screen.SettingPreferencesUI).contains(R.string.setting_page_preferences_ui))
        assertTrue(aliases(Screen.SettingPreferencesGeneral).contains(R.string.setting_page_preferences_general))
        assertTrue(aliases(Screen.SettingModels()).contains(R.string.setting_model_page_title))
    }
}
