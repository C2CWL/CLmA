package com.clma.app.ui.pages.setting.components

import com.clma.ai.provider.BalanceOption
import com.clma.ai.provider.CustomBody
import com.clma.ai.provider.CustomHeader
import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderSetting
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class ProviderDestinationTest {
    private val mainHeader = CustomHeader("X-Relay-Key", "original-header")
    private val modelHeader = CustomHeader("Authorization", "model-token")
    private val prior = ProviderSetting.OpenAI(
        baseUrl = "https://relay.example/tenant-a/v1",
        apiKey = "original-key",
        customHeaders = listOf(mainHeader),
        balanceOption = BalanceOption(enabled = true, headers = listOf(mainHeader)),
        models = listOf(Model(modelId = "custom-model", customHeaders = listOf(modelHeader),
            customBodies = listOf(CustomBody("extra", JsonPrimitive("private"))))),
    )

    @Test fun newProviderRecognizesOfficialOpenAIAndExplicitCodexRoutes() {
        for (base in listOf(
            "https://API.OPENAI.com:443/v1/", "https://proxy.example:8443/codex/v1",
            "https://proxy.example/team/codex/v1/", "https://chatgpt.com/backend-api/codex",
            "https://proxy.example/backend-api/codex/",
        )) {
            assertTrue(base, prefersResponses(base))
        }
    }

    @Test fun genericAndOtherRelayRoutesDoNotOptInBasedOnNames() {
        for (base in listOf(
            "https://api.openai.com.example/v1", "https://api.openai.com:8443/v1",
            "https://proxy.example/v1", "https://proxy.example/grok/v1", "https://proxy.example/supergrok/v1",
            "https://proxy.example/notcodex/v1", "https://proxy.example/codex/v1/other",
            "https://proxy.example/v1?path=/codex/v1", "not a URL",
        )) {
            val draft = prior.copy(name = "ChatGPT", baseUrl = base, useResponseApi = true)
            assertFalse(base, (draft.withNewProviderProtocol(null) as ProviderSetting.OpenAI).useResponseApi)
        }
    }

    @Test fun explicitProtocolWinsAndSavedProvidersAreNotMigrated() {
        val draft = ProviderSetting.OpenAI(includeHistoryReasoning = false)
        assertTrue((draft.withNewProviderProtocol(null) as ProviderSetting.OpenAI).useResponseApi)
        assertEquals(draft, draft.withNewProviderProtocol(false))
        assertEquals(prior.copy(useResponseApi = true), prior.withNewProviderProtocol(true))
        val saved = prior.withBaseAddress("https://proxy.example/codex/v1") as ProviderSetting.OpenAI
        assertFalse(saved.useResponseApi)
        val other = ProviderSetting.Claude()
        assertSame(other, other.withNewProviderProtocol(true))
    }

    @Test fun sameCanonicalDestinationKeepsCredentials() {
        val saved = prior.withBaseAddress("https://RELAY.example:443/tenant-a/v1/") as ProviderSetting.OpenAI
        assertEquals(prior.apiKey, saved.apiKey)
        assertEquals(prior.customHeaders, saved.customHeaders)
        assertEquals(prior.models, saved.models)
        assertEquals(prior.balanceOption, saved.balanceOption)
    }

    @Test fun differentSchemePortHostOrRelayPathNeverCopiesCredentials() {
        for (address in listOf(
            "http://relay.example/tenant-a/v1", "https://relay.example:444/tenant-a/v1",
            "https://other.example/tenant-a/v1", "https://relay.example/tenant-b/v1",
        )) {
            val saved = prior.withBaseAddress(address) as ProviderSetting.OpenAI
            assertEquals("", saved.apiKey)
            assertTrue(saved.customHeaders.isEmpty())
            assertEquals(BalanceOption(), saved.balanceOption)
            assertEquals(prior.models.single().id, saved.models.single().id)
            assertTrue(saved.models.single().customHeaders.isEmpty())
            assertTrue(saved.models.single().customBodies.isEmpty())
        }
    }

    @Test fun changedProtocolDefaultAndResetDoNotRetainOldKey() {
        val current = prior.copy(baseUrl = "https://api.openai.com/v1")
        val converted = current.convertTo(ProviderSetting.Claude::class) as ProviderSetting.Claude
        assertEquals("https://api.anthropic.com/v1", converted.baseUrl)
        assertEquals("", converted.apiKey)
        assertTrue(converted.customHeaders.isEmpty())
        val restored = prior.resetBaseUrlToDefault() as ProviderSetting.OpenAI
        assertEquals(current.baseUrl, restored.baseUrl)
        assertEquals("", restored.apiKey)
        assertEquals(current.apiKey, (current.resetBaseUrlToDefault() as ProviderSetting.OpenAI).apiKey)
    }

    @Test fun vertexChangeDoesNotMoveServiceAccountCredentialsOrInheritedHeaders() {
        val vertex = ProviderSetting.Google(
            vertexAI = true, useServiceAccount = true, projectId = "first",
            privateKey = "private-key", serviceAccountEmail = "account@example.test",
            customHeaders = listOf(mainHeader),
        )
        val changed = vertex.retargetCredentials(vertex.copy(projectId = "next")) as ProviderSetting.Google
        assertEquals("next", changed.projectId)
        assertEquals("", changed.privateKey)
        assertEquals("", changed.serviceAccountEmail)
        assertTrue(changed.customHeaders.isEmpty())
    }

    @Test fun catalogIdentityDisregardsDisplayAndModelEditsButIncludesCredentialsAndDestination() {
        assertTrue(sameCatalogInputs(prior, prior.copy(name = "New name", models = emptyList())))
        assertFalse(sameCatalogInputs(prior, prior.copy(apiKey = "another")))
        assertFalse(sameCatalogInputs(prior, prior.copy(customHeaders = emptyList())))
        assertFalse(sameCatalogInputs(prior, prior.copy(baseUrl = "https://relay.example/tenant-b/v1")))
    }

    @Test fun addressWithEmbeddedCredentialsOrQueryCannotBeApplied() {
        assertNull(canonicalProviderBase("https://user:password@relay.example/v1"))
        assertNull(canonicalProviderBase("https://relay.example/v1?auth=example"))
        assertNull(canonicalProviderBase("https://relay.example/v1#anything"))
    }

    @Test fun catalogRefreshFailureKeepsLastWorkingListButNeverSharesAcrossKeys() {
        val latest = ProviderCatalogSnapshot().success(prior, listOf(Model(modelId = "z"), Model(modelId = "a")))
        val stale = latest.start().failure(prior)
        assertTrue(stale.failedFor(prior))
        assertEquals(listOf("a", "z"), stale.modelsFor(prior.copy(name = "Edited")).map { it.modelId })
        val nextAccount = prior.copy(apiKey = "different")
        assertTrue(stale.modelsFor(nextAccount).isEmpty())
        assertFalse(stale.failedFor(nextAccount))
        val empty = stale.success(prior, emptyList())
        assertFalse(empty.failedFor(prior))
        assertTrue(empty.modelsFor(prior).isEmpty())
    }
}
