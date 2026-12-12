package com.clma.app.ui.pages.setting

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.clma.app.R
import kotlinx.coroutines.flow.collect
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class ProviderDetailTabsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun tapConfigurationFromModelsDoesNotStartPagerAnimation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val config = context.getString(R.string.setting_provider_page_configuration)
        val models = context.getString(R.string.setting_provider_page_models)
        val scrolling = mutableListOf<Boolean>()
        compose.setContent {
            val pager = rememberPagerState(initialPage = 1) { 3 }
            LaunchedEffect(pager) { snapshotFlow { pager.isScrollInProgress }.collect { scrolling.add(it) } }
            Column {
                HorizontalPager(pager, Modifier.fillMaxWidth().height(140.dp)) { page ->
                    Text("Provider tab content $page")
                }
                ProviderDetailTabs(pager)
            }
        }

        compose.onNodeWithText(models).assertIsSelected()
        compose.onNodeWithText(config).performClick().assertIsSelected()
        compose.onNodeWithText("Provider tab content 0").assertIsDisplayed()
        compose.runOnIdle { assertFalse("Direct tab selection must not animate the pager", scrolling.any { it }) }
    }
}
