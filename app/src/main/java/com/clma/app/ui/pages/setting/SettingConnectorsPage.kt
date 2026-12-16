package com.clma.app.ui.pages.setting

import androidx.compose.runtime.Composable

/**
 * Kept for navigation stacks saved before the connectors screen was retired:
 * they land on the MCP settings page instead.
 */
@Composable
internal fun LegacyConnectorsRedirect() = SettingMcpPage()
