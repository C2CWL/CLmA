package com.clma.app.ui.pages.setting

import com.clma.app.utils.userMessage
import androidx.compose.ui.platform.LocalContext
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Play
import me.rerere.hugeicons.stroke.Delete01
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.clma.app.ui.theme.SettingsTopBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import com.clma.app.ui.theme.SettingsSegment
import com.clma.app.ui.theme.SettingsSegmentedRow
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import com.clma.highlight.LocalCodeHighlighter
import com.clma.app.R
import com.clma.app.ui.pages.setting.components.ProviderFilledTextField
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.richtext.HighlightCodeVisualTransformation
import com.clma.app.ui.components.ui.FormItem
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.theme.CustomColors
import com.clma.app.ui.theme.JetbrainsMono
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.utils.plus
import com.clma.search.DoubaoSearchMode
import com.clma.search.SearchCommonOptions
import com.clma.search.SearchResult
import com.clma.search.SearchService
import com.clma.search.SearchServiceOptions
import com.clma.search.SearXNGAuthMode
import com.clma.search.withSearchUrl
import com.clma.search.limitedBy
import org.koin.androidx.compose.koinViewModel
import kotlin.uuid.Uuid

@Composable
fun SettingSearchDetailPage(
    serviceId: Uuid,
    vm: SettingVM = koinViewModel()
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val nav = LocalNavController.current

    val service = settings.searchServices.find { it.id == serviceId } ?: return
    val serviceIndex = settings.searchServices.indexOf(service)
    // Keyed on the id, not the whole object: re-keying on every persisted echo used to reset the
    // editor to a stale copy while the user was still typing (IME desync / lost characters).
    var options by remember(service.id) { mutableStateOf(service) }

    fun save(updated: SearchServiceOptions) {
        options = updated
        vm.updateSettings { current ->
            current.copy(
                searchServices = current.searchServices.map { if (it.id == updated.id) updated else it }
            )
        }
    }

    Scaffold(
        topBar = {
            SettingsTopBar(
                title = {
                    Text(options.displayName)
                },
                navigationIcon = {
                    BackButton()
                },
                actions = {
                    if (settings.searchServices.size > 1) {
                        IconButton(
                            onClick = {
                                val newServices = settings.searchServices.toMutableList()
                                newServices.removeAt(serviceIndex)
                                vm.updateSettings(settings.copy(searchServices = newServices))
                                nav.popBackStack()
                            }
                        ) {
                            Icon(
                                imageVector = HugeIcons.Delete01,
                                contentDescription = stringResource(R.string.delete)
                            )
                        }
                    }
                },

            )
        },

        containerColor = CustomColors.topBarColors.containerColor
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            contentPadding = padding + PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item("config") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = CustomColors.listItemColors.containerColor
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .animateContentSize()
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.setting_page_search_config),
                            style = MaterialTheme.typography.titleMedium
                        )

                        SearchServiceOptionsEditor(
                            options = options,
                            onUpdateOptions = { save(it) }
                        )

                        ProvideTextStyle(MaterialTheme.typography.labelMedium) {
                            SearchService.getService(options).Description()
                        }
                    }
                }
            }

            item("test") {
                SearchTestSection(
                    options = options,
                    commonOptions = settings.searchCommonOptions
                )
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
@Composable
private fun SearchServiceOptionsEditor(
    options: SearchServiceOptions,
    onUpdateOptions: (SearchServiceOptions) -> Unit
) {
    when (options) {
        is SearchServiceOptions.TavilyOptions -> {
            TavilyOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.ExaOptions -> {
            ExaOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.ZhipuOptions -> {
            ZhipuOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.DoubaoOptions -> {
            DoubaoOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.SearXNGOptions -> {
            SearXNGOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.LinkUpOptions -> {
            SearchLinkUpOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.BraveOptions -> {
            BraveOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.MetasoOptions -> {
            MetasoOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.OllamaOptions -> {
            OllamaOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.PerplexityOptions -> {
            PerplexityOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.BingLocalOptions -> {}
        is SearchServiceOptions.DuckDuckGoOptions -> {}
        is SearchServiceOptions.FirecrawlOptions -> {
            FirecrawlOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.JinaOptions -> {
            JinaOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.BochaOptions -> {
            BochaOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.GrokOptions -> {
            GrokOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.TinyfishOptions -> {
            TinyfishOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.SerperOptions -> {
            SerperOptions(options) { onUpdateOptions(it) }
        }
        is SearchServiceOptions.CustomJsOptions -> {
            CustomJsOptions(options) { onUpdateOptions(it) }
        }
    }
}

@Composable
private fun SearchTestSection(
    options: SearchServiceOptions,
    commonOptions: SearchCommonOptions
) {
    var query by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Result<SearchResult>?>(null) }
    val scope = rememberCoroutineScope()

    Card(
        colors = CardDefaults.cardColors(
            containerColor = CustomColors.listItemColors.containerColor
        )
    ) {
        Column(
            modifier = Modifier
                .animateContentSize()
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.setting_page_search_test),
                style = MaterialTheme.typography.titleMedium
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val fieldLabel = stringResource(R.string.setting_page_search_test_query_hint)
                ProviderFilledTextField(
                    label = "",
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f).semantics { contentDescription = fieldLabel },
                    placeholder = stringResource(R.string.setting_page_search_test_query_hint),
                )

                IconButton(
                    onClick = {
                        if (query.isNotBlank() && !testing) {
                            testing = true
                            result = null
                            scope.launch {
                                val service = SearchService.getService(options)
                                val params = JsonObject(
                                    mapOf("query" to JsonPrimitive(query))
                                )
                                result = service.search(params, commonOptions, options)
                                    .map { it.limitedBy(commonOptions) }
                                testing = false
                            }
                        }
                    },
                    enabled = query.isNotBlank() && !testing
                ) {
                    if (testing) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(4.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = HugeIcons.Play,
                            contentDescription = stringResource(R.string.setting_page_search_test_run)
                        )
                    }
                }
            }

            result?.let { res ->
                res.onSuccess { searchResult ->
                    searchResult.answer?.let { answer ->
                        Text(
                            text = answer,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    searchResult.items.forEachIndexed { index, item ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${index + 1}. ${item.title}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = item.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = item.text.take(200),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                res.onFailure { error ->
                    Text(
                        text = error.userMessage(LocalContext.current),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
internal fun TavilyOptions(
    options: SearchServiceOptions.TavilyOptions,
    onUpdateOptions: (SearchServiceOptions.TavilyOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_depth))
        }
    ) {
        val depthOptions = listOf("basic", "advanced")
        SettingsSegmentedRow(
            modifier = Modifier.fillMaxWidth()
        ) {
            depthOptions.forEachIndexed { index, depth ->
                SettingsSegment(

                    onClick = {
                        onUpdateOptions(options.copy(depth = depth))
                    },
                    selected = options.depth == depth
                ) {
                    Text(depth.replaceFirstChar { it.uppercase() })
                }
            }
        }
    }
}

@Composable
internal fun ExaOptions(
    options: SearchServiceOptions.ExaOptions,
    onUpdateOptions: (SearchServiceOptions.ExaOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }
}

@Composable
internal fun ZhipuOptions(
    options: SearchServiceOptions.ZhipuOptions,
    onUpdateOptions: (SearchServiceOptions.ZhipuOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }
}

@Composable
internal fun DoubaoOptions(
    options: SearchServiceOptions.DoubaoOptions,
    onUpdateOptions: (SearchServiceOptions.DoubaoOptions) -> Unit
) {
    FormItem(label = { Text(stringResource(R.string.search_detail_api_key)) }) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = { onUpdateOptions(options.copy(apiKey = it)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(label = { Text("Mode") }) {
        val modes = DoubaoSearchMode.entries
        SettingsSegmentedRow(modifier = Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, mode ->
                SettingsSegment(

                    onClick = { onUpdateOptions(options.copy(mode = mode)) },
                    selected = options.mode == mode
                ) {
                    Text(mode.name.lowercase().replaceFirstChar(Char::uppercase))
                }
            }
        }
    }
}

@Composable
internal fun SearXNGOptions(
    options: SearchServiceOptions.SearXNGOptions,
    onUpdateOptions: (SearchServiceOptions.SearXNGOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_url))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_url)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.url,
            onValueChange = {
                onUpdateOptions(options.withSearchUrl(it))
            },
            supportingText = { Text(stringResource(R.string.searxng_detail_url_note)) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_engines))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_engines)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.engines,
            onValueChange = {
                onUpdateOptions(options.copy(engines = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_language))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_language)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.language,
            onValueChange = {
                onUpdateOptions(options.copy(language = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(label = { Text(stringResource(R.string.searxng_detail_auth)) }) {
        val modes = SearXNGAuthMode.entries
        SettingsSegmentedRow(modifier = Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, mode ->
                SettingsSegment(

                    onClick = { onUpdateOptions(options.copy(authMode = mode)) },
                    selected = options.effectiveAuthMode == mode,
                ) {
                    Text(stringResource(when (mode) {
                        SearXNGAuthMode.NONE -> R.string.searxng_detail_no_auth
                        SearXNGAuthMode.BASIC -> R.string.searxng_detail_basic
                        SearXNGAuthMode.BEARER -> R.string.searxng_detail_bearer
                    }))
                }
            }
        }
    }

    when (options.effectiveAuthMode) {
        SearXNGAuthMode.NONE -> Unit
        SearXNGAuthMode.BASIC -> {
            FormItem(label = { Text(stringResource(R.string.search_detail_username)) }) {
                val fieldLabel = stringResource(R.string.search_detail_username)
                ProviderFilledTextField(
                    label = "",
                    value = options.username,
                    onValueChange = { onUpdateOptions(options.copy(username = it)) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
                )
            }
            FormItem(label = { Text(stringResource(R.string.search_detail_password)) }) {
                val fieldLabel = stringResource(R.string.search_detail_password)
                ProviderFilledTextField(
                    label = "",
                    value = options.password,
                    onValueChange = { onUpdateOptions(options.copy(password = it)) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
        }
        SearXNGAuthMode.BEARER -> {
            FormItem(label = { Text(stringResource(R.string.searxng_detail_token)) }) {
                val fieldLabel = stringResource(R.string.searxng_detail_token)
                ProviderFilledTextField(
                    label = "",
                    value = options.bearerToken,
                    onValueChange = { onUpdateOptions(options.copy(bearerToken = it)) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = { Text(stringResource(R.string.searxng_detail_token_note)) },
                )
            }
        }
    }
}

@Composable
internal fun SearchLinkUpOptions(
    options: SearchServiceOptions.LinkUpOptions,
    onUpdateOptions: (SearchServiceOptions.LinkUpOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_depth))
        }
    ) {
        val depthOptions = listOf("standard", "deep")
        SettingsSegmentedRow(
            modifier = Modifier.fillMaxWidth()
        ) {
            depthOptions.forEachIndexed { index, depth ->
                SettingsSegment(

                    onClick = {
                        onUpdateOptions(options.copy(depth = depth))
                    },
                    selected = options.depth == depth
                ) {
                    Text(depth.replaceFirstChar { it.uppercase() })
                }
            }
        }
    }
}

@Composable
internal fun BraveOptions(
    options: SearchServiceOptions.BraveOptions,
    onUpdateOptions: (SearchServiceOptions.BraveOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }
}

@Composable
internal fun SerperOptions(
    options: SearchServiceOptions.SerperOptions,
    onUpdateOptions: (SearchServiceOptions.SerperOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }
}

@Composable
internal fun MetasoOptions(
    options: SearchServiceOptions.MetasoOptions,
    onUpdateOptions: (SearchServiceOptions.MetasoOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }
}

@Composable
internal fun OllamaOptions(
    options: SearchServiceOptions.OllamaOptions,
    onUpdateOptions: (SearchServiceOptions.OllamaOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }
}

@Composable
internal fun PerplexityOptions(
    options: SearchServiceOptions.PerplexityOptions,
    onUpdateOptions: (SearchServiceOptions.PerplexityOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_max_tokens))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_max_tokens)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.maxTokens?.takeIf { it > 0 }?.toString() ?: "",
            onValueChange = { value ->
                onUpdateOptions(options.copy(maxTokens = value.toIntOrNull()))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_max_tokens_per_page))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_max_tokens_per_page)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.maxTokensPerPage?.takeIf { it > 0 }?.toString() ?: "",
            onValueChange = { value ->
                onUpdateOptions(options.copy(maxTokensPerPage = value.toIntOrNull()))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
    }
}

@Composable
internal fun FirecrawlOptions(
    options: SearchServiceOptions.FirecrawlOptions,
    onUpdateOptions: (SearchServiceOptions.FirecrawlOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }
}

@Composable
internal fun JinaOptions(
    options: SearchServiceOptions.JinaOptions,
    onUpdateOptions: (SearchServiceOptions.JinaOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_search_url))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_search_url)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.searchUrl,
            onValueChange = {
                onUpdateOptions(options.copy(searchUrl = it.trim()))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            placeholder = "https://s.jina.ai/"
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_scrape_url))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_scrape_url)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.scrapeUrl,
            onValueChange = {
                onUpdateOptions(options.copy(scrapeUrl = it.trim()))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            placeholder = "https://r.jina.ai/"
        )
    }
}

@Composable
internal fun BochaOptions(
    options: SearchServiceOptions.BochaOptions,
    onUpdateOptions: (SearchServiceOptions.BochaOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_summary))
        },
        description = {
            Text(stringResource(R.string.search_detail_summary_desc))
        },
        tail = {
            Switch(
                checked = options.summary,
                onCheckedChange = { checked ->
                    onUpdateOptions(options.copy(summary = checked))
                }
            )
        }
    )
}

@Composable
internal fun TinyfishOptions(
    options: SearchServiceOptions.TinyfishOptions,
    onUpdateOptions: (SearchServiceOptions.TinyfishOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }
}

@Composable
internal fun GrokOptions(
    options: SearchServiceOptions.GrokOptions,
    onUpdateOptions: (SearchServiceOptions.GrokOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_api_key))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_api_key)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.apiKey,
            onValueChange = {
                onUpdateOptions(options.copy(apiKey = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_model))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_model)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.model,
            onValueChange = {
                onUpdateOptions(options.copy(model = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_custom_url))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_custom_url)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.customUrl,
            onValueChange = {
                onUpdateOptions(options.copy(customUrl = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_system_prompt))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_system_prompt)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.systemPrompt,
            onValueChange = {
                onUpdateOptions(options.copy(systemPrompt = it))
            },
            minLines = 3,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel }
        )
    }
}

@Composable
internal fun CustomJsOptions(
    options: SearchServiceOptions.CustomJsOptions,
    onUpdateOptions: (SearchServiceOptions.CustomJsOptions) -> Unit
) {
    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_name))
        }
    ) {
        val fieldLabel = stringResource(R.string.search_detail_name)
        ProviderFilledTextField(
            label = "",
            maxLines = Int.MAX_VALUE,
            value = options.name,
            onValueChange = {
                onUpdateOptions(options.copy(name = it))
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = fieldLabel },
            placeholder = stringResource(R.string.search_detail_custom_search_placeholder)
        )
    }

    val highlighter = LocalCodeHighlighter.current
    val darkMode = LocalDarkMode.current

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_search_script))
        }
    ) {
        OutlinedTextField(
            value = options.searchScript,
            onValueChange = {
                onUpdateOptions(options.copy(searchScript = it))
            },
            modifier = Modifier.fillMaxWidth(),
            minLines = 8,
            maxLines = 20,
            visualTransformation = HighlightCodeVisualTransformation(
                language = "javascript",
                highlighter = highlighter,
                darkMode = darkMode
            ),
            textStyle = MaterialTheme.typography.bodySmall.merge(fontFamily = JetbrainsMono),
        )
    }

    FormItem(
        label = {
            Text(stringResource(R.string.search_detail_scrape_script))
        },
        description = {
            Text(stringResource(R.string.search_detail_scrape_script_desc))
        }
    ) {
        OutlinedTextField(
            value = options.scrapeScript,
            onValueChange = {
                onUpdateOptions(options.copy(scrapeScript = it))
            },
            modifier = Modifier.fillMaxWidth(),
            minLines = 4,
            maxLines = 20,
            placeholder = {
                Text(
                    text = SearchServiceOptions.CustomJsOptions.DEFAULT_SCRAPE_SCRIPT.trimIndent(),
                    style = MaterialTheme.typography.bodySmall.merge(fontFamily = JetbrainsMono),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            },
            visualTransformation = HighlightCodeVisualTransformation(
                language = "javascript",
                highlighter = highlighter,
                darkMode = darkMode
            ),
            textStyle = MaterialTheme.typography.bodySmall.merge(fontFamily = JetbrainsMono),
        )
    }
}
