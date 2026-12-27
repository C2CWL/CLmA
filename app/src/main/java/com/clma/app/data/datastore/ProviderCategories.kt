package com.clma.app.data.datastore

import androidx.annotation.StringRes
import com.clma.ai.provider.ProviderSetting
import com.clma.app.R
import kotlin.uuid.Uuid

/** Display groups only: no persisted provider IDs, addresses, or enabled states are migrated. */
enum class ProviderCategory(@StringRes val titleRes: Int) {
    INTERNATIONAL_OFFICIAL(R.string.setting_provider_category_international_official),
    INTERNATIONAL_THIRD_PARTY(R.string.setting_provider_category_international_third_party),
    DOMESTIC_OFFICIAL(R.string.setting_provider_category_domestic_official),
    DOMESTIC_THIRD_PARTY(R.string.setting_provider_category_domestic_third_party),
    SUBSCRIPTION(R.string.setting_provider_category_subscription),
    LOCAL(R.string.setting_provider_category_local),
    OTHER(R.string.setting_provider_category_other),
}

val API_PROVIDER_CATEGORIES = listOf(
    ProviderCategory.INTERNATIONAL_OFFICIAL,
    ProviderCategory.INTERNATIONAL_THIRD_PARTY,
    ProviderCategory.DOMESTIC_OFFICIAL,
    ProviderCategory.DOMESTIC_THIRD_PARTY,
)

private val BUILT_IN_PROVIDER_CATEGORY: Map<Uuid, ProviderCategory> = buildMap {
    put(Uuid.parse("56a94d29-c88b-41c5-8e09-38a7612d6cf8"), ProviderCategory.DOMESTIC_THIRD_PARTY) // 硅基流动
    put(Uuid.parse("f099ad5b-ef03-446d-8e78-7e36787f780b"), ProviderCategory.DOMESTIC_OFFICIAL) // DeepSeek
    put(Uuid.parse("d6c4d8c6-3f62-4ca9-a6f3-7ade6b15ecc3"), ProviderCategory.DOMESTIC_OFFICIAL) // 月之暗面
    put(Uuid.parse("f76cae46-069a-4334-ab8e-224e4979e58c"), ProviderCategory.DOMESTIC_OFFICIAL) // 阿里云百炼
    put(Uuid.parse("3dfd6f9b-f9d9-417f-80c1-ff8d77184191"), ProviderCategory.DOMESTIC_OFFICIAL) // 火山引擎
    put(Uuid.parse("3bc40dc1-b11a-46fa-863b-6306971223be"), ProviderCategory.DOMESTIC_OFFICIAL) // 智谱AI开放平台
    put(Uuid.parse("f4f8870e-82d3-495b-9b64-d58e508b3b2c"), ProviderCategory.DOMESTIC_OFFICIAL) // 阶跃星辰
    put(Uuid.parse("ef5d149b-8e34-404b-818c-6ec242e5c3c5"), ProviderCategory.DOMESTIC_OFFICIAL) // 腾讯Hunyuan
    put(Uuid.parse("a2bafe83-eaf8-47bf-a8c7-3dd82d89f637"), ProviderCategory.DOMESTIC_OFFICIAL) // MIMO
    put(Uuid.parse("b4deabea-20fb-4101-a74c-65679c7e4754"), ProviderCategory.DOMESTIC_OFFICIAL) // MiniMax (anthropic/v1 - minimaxi)
    put(Uuid.parse("b55716c7-e465-4666-a788-4243aab13fb3"), ProviderCategory.DOMESTIC_OFFICIAL) // MiniMax (anthropic/v1 - minimax.io)
    put(Uuid.parse("1eeea727-9ee5-4cae-93e6-6fb01a4d051e"), ProviderCategory.INTERNATIONAL_OFFICIAL) // OpenAI
    put(Uuid.parse("6ab18148-c138-4394-a46f-1cd8c8ceaa6d"), ProviderCategory.INTERNATIONAL_OFFICIAL) // Gemini
    put(Uuid.parse("d5734028-d39b-4d41-9841-fd648d65440e"), ProviderCategory.INTERNATIONAL_THIRD_PARTY) // OpenRouter
    put(Uuid.parse("386e0f29-8228-4512-affe-8fd8add82d88"), ProviderCategory.INTERNATIONAL_THIRD_PARTY) // Vercel AI Gateway
    put(Uuid.parse("ff3cde7e-0f65-43d7-8fb2-6475c99f5990"), ProviderCategory.INTERNATIONAL_OFFICIAL) // xAI
    put(Uuid.parse("7aca3545-3430-4dee-8330-2be5f9d09c60"), ProviderCategory.INTERNATIONAL_OFFICIAL) // Mistral
}

fun ProviderSetting.category(): ProviderCategory = when (this) {
    is ProviderSetting.LlamaCppLocal -> ProviderCategory.LOCAL
    is ProviderSetting.Codex, is ProviderSetting.Grok, is ProviderSetting.GeminiOAuth ->
        ProviderCategory.SUBSCRIPTION
    else -> BUILT_IN_PROVIDER_CATEGORY[id] ?: ProviderCategory.OTHER
}

/**
 * A null category is the overview. It shows enabled providers, or searches across the catalog.
 * Category pages never duplicate enabled providers already shown on the overview.
 */
internal fun visibleProviders(
    providers: List<ProviderSetting>,
    category: ProviderCategory?,
    query: String,
): List<ProviderSetting> = providers.filter { provider ->
    val inSection = if (category != null) {
        !provider.enabled && provider.category() == category
    } else {
        query.isNotBlank() || provider.enabled
    }
    inSection && provider.name.contains(query.trim(), ignoreCase = true)
}

/** Reorder only the visible members of one group, leaving hidden providers in their original slots. */
internal fun moveProviderWithinSection(
    providers: List<ProviderSetting>,
    category: ProviderCategory?,
    fromId: String,
    toId: String,
): List<ProviderSetting> {
    val visible = visibleProviders(providers, category, "").toMutableList()
    val from = visible.indexOfFirst { it.id.toString() == fromId }
    val to = visible.indexOfFirst { it.id.toString() == toId }
    if (from < 0 || to < 0 || from == to) return providers
    visible.add(to, visible.removeAt(from))
    val members = visible.mapTo(mutableSetOf()) { it.id }
    val next = visible.iterator()
    return providers.map { if (it.id in members) next.next() else it }
}

/**
 * 已从 [DEFAULT_PROVIDERS] 删除的上游赞助 / 中转内置服务商。
 *
 * 两类：条目里带返利或推广链接的中转（AiHubMix / APIMart / 小马算力 / 随想AI网关 /
 * MaruCode / AckAI / UnifyLLM / 302.AI），以及上游官方的赞助中转（RikkaHub）。
 * CLmA 不是官方、也没收赞助费，所以一律不预置。新装不再出现；老用户由 PreferencesStore
 * 做一次性清理（只删没被动过的行）。
 */
val REMOVED_SPONSORED_PROVIDER_IDS: Set<Uuid> = setOf(
    Uuid.parse("1b1395ed-b702-4aeb-8bc1-b681c4456953"), // AiHubMix
    Uuid.parse("2a05506f-3a59-450a-a493-33a82bc85a81"), // APIMart
    Uuid.parse("da020a90-f7b3-4c29-b90e-c511a0630630"), // 小马算力
    Uuid.parse("aecf04fd-cb5c-4582-aed2-e8bf393923fd"), // 随想AI网关
    Uuid.parse("afbc54ad-807e-4455-9594-7d7a546356ad"), // MaruCode
    Uuid.parse("53027b08-1b58-43d5-90ed-29173203e3d8"), // AckAI
    Uuid.parse("4da09554-8844-4cc8-a4a9-fe1b2515e91b"), // UnifyLLM
    Uuid.parse("da93779f-3956-48cc-82ef-67bb482eaaf7"), // 302.AI
    Uuid.parse("a8d2d463-e8c0-41f2-b89e-f5eb8e716cce"), // RikkaHub（官方赞助中转）
)
