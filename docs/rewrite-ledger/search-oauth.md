# 重写台账：search 与 oauth 模块

负责范围只有 `search/` 和 `oauth/` 两个模块。总计划见 `docs/upstream-rewrite.md`（块 9、块 10），本文件只记这两块的进度。

方法：先按现有行为写规格和新测试，再从头写新实现（不逐行翻译旧代码、不保留上游注释和非公开标识符）；旧测试保留作等价检查。公开 API 不变；任何持久化/线上格式（@Serializable 类名、@SerialName、字段名、默认值、多态判别名、重定向地址、通知渠道 id）一律不变。

## oauth（块 10）—— PR #728，已合并（2026-12-16）

| 文件 | 状态 | 说明 |
|---|---|---|
| oauth/src/main/java/com/clma/oauth/OAuthAuthorizationLauncher.kt | rewritten | 公开 API 不变 |
| oauth/src/main/java/com/clma/oauth/OAuthHttpClient.kt | rewritten | 公开 API、请求参数顺序、注册 JSON（字段名/默认值/省略 null）、错误信息格式均不变；新测试 OAuthHttpClientSpecTest |
| oauth/src/main/java/com/clma/oauth/OAuthCallbackForegroundService.kt | rewritten | 类名（清单里登记）、通知渠道 id `oauth_callback`、通知 id 24001 不变；内部 intent action 改成 com.clma 前缀（未导出、无人读取） |
| oauth/src/main/java/com/clma/oauth/OAuthLoopbackCallbackServer.kt | rewritten | 重定向地址仍是 `http://localhost:<端口><路径>`、只绑 127.0.0.1；400/409/200 判定与回调内容不变；浏览器结果页改为自写的同风格页面（文字不变）；新测试 OAuthLoopbackCallbackServerSpecTest |
| oauth/src/test/.../OAuthHttpClientTest.kt、OAuthLoopbackCallbackServerTest.kt | upstream（保留） | 作等价检查，块 18 再换 |
| oauth/build.gradle.kts、AndroidManifest.xml、res/* | 未动 | 构建配置与资源，块 17/最后一轮处理 |

令牌的保存（McpOAuthCoordinator、设置里的 oauth 字段）在 app 模块，不属于本块，没有改。

## search（块 9）

分三个 PR：#734（9a，已合并）、#735（9b）、#736（9c）。

| 文件 | 状态 | 说明 |
|---|---|---|
| search/.../ProviderSupport.kt | 新增（自写） | 各服务商共用：工具参数表构建、参数读取、多 key 轮换、请求发送、"获取 API Key" 按钮 |
| TavilySearchService.kt、ExaSearchService.kt、FirecrawlSearchService.kt、JinaSearchService.kt、BraveSearchService.kt、SerperSearchService.kt、LinkUpService.kt、BochaSearchService.kt | rewritten（9a） | 服务商名、给模型看的参数表、接口地址、请求头、请求体（含字段顺序）、结果映射、错误文字不变；响应解析类改成私有；Exa 为旧测试保留 ExaData/ExaResult/mapSearchResult/buildSearchRequestBody/buildScrapeRequestBody 这几个内部名；删掉无人使用的顶层 FirecrawlSearchResult* 类 |
| DoubaoSearchService.kt、ZhipuSearchService.kt、MetasoSearchService.kt、OllamaSearchService.kt、PerplexitySearchService.kt、GrokSearchService.kt、TinyfishSearchService.kt、BingSearchService.kt、CustomJsSearchService.kt | rewritten（9b） | 同上；豆包为旧测试保留 parseResponse；Bing 的抓取（经出口防护）逻辑不变 |
| SearchService.kt | rewritten（9c） | 接口签名不变；新的 ProviderCatalog 一张表管名称和默认实例；boundedBody 改用 okio 实现；Call.await 重写 |
| SearchServiceOptions.kt | 格式锁定（9c 从 SearchService.kt 原样移出） | 这些是存进设置和备份的类：类名、@SerialName、字段名/类型、默认值（含 Custom JS 默认脚本、Grok 默认提示词）都是存储格式，**不能改写**；只把 TYPES/create 改成委托给 ProviderCatalog。新测试 SearchServiceOptionsFormatSpecTest 把格式钉住 |
| SearchResultLimits.kt、DuckDuckGoSearchService.kt、SearXNGService.kt、SearXNGTransport.kt、extract/*、net/* | 未动 | 台账显示基本是 CLmA 自己写的（<50%），SearchResult 等也是序列化类 |
| test/ExampleUnitTest.kt、androidTest/ExampleInstrumentedTest.kt | 已删除（9c） | 模板废测试 |
| test/ExaSearchServiceTest.kt、DoubaoSearchServiceTest.kt | upstream（保留） | 作等价检查，块 18 再换 |
| search/build.gradle.kts、res/* | 未动 | 构建配置与资源，最后一轮处理 |

新测试：HttpProvidersSpecTest、HttpProvidersBSpecTest（用假 HTTP 拦截器核对请求和解析）、SearchServiceOptionsFormatSpecTest；辅助 FakeSearchHttp。

## 剩下的风险 / 没做的
- SearchServiceOptions.kt 里的设置类和两段默认 JS 模板文字来自上游，但它们是存储格式，改了会让老用户的设置读错或默认脚本变样，只能保留。到最后讨论去署名时要单独说明。
- oauth/search 的 build.gradle.kts、清单、字符串资源仍和上游相近，归到块 17/最后一轮。
- 这些改动都没在真机上试过；MCP 登录（oauth）建议发版后实际登一次。
