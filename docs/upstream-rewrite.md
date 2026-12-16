# CLmA：逐步替换 RikkaHub 上游代码 —— 计划与台账

更新：2026-12-16（美东时间）。对比基准：CLmA main @ f9f395b（#724 之后）vs rikkahub/rikkahub master（codeload 当日 tarball）。
方法：只比内容不比历史。包名 me.rerere.rikkahub→com.clma.app 统一后，每个源码文件取两种相似度的较大值：
(1) 同路径（或同名唯一）文件逐行 diff 的匹配比例；(2) 本文件“有意义的行”（≥12 字符、非 import/注释）在上游全仓出现的比例。
原始数据：similarity.json、ledger-files.tsv（每个文件一行，含状态）。

## 总体情况
- 源码文件 2396 个、约 34 万行（不含 third_party、build、node_modules）。
- 按行算，约 26%（同路径口径）~37%（全仓口径，偏高估）仍来自上游。
- 文件状态：upstream（≥80% 相似）512 个 ≈ 6.7 万行；mixed（30–80%）327 个 ≈ 8.4 万行；own/rewritten（<30%）1557 个。
- 资源/assets 611 个文件里有 82 个与上游逐字节相同（图标、字体、部分 xml），最后一轮单独处理。
- 注意：上游自分叉后也在变，所以“0% 相似”的文件可能只是上游已经删改；改名文件（如 RikkaHubApp→ClmaApp）靠全仓口径兜底。mermaid.min.js、Google Sans 字体等是第三方，不算 RikkaHub 代码，不需要重写，按各自许可证保留。

## 重写方法（洁净室）
用户目标：全部重写完后不再保留 RikkaHub 署名/许可证。为此每块都：
1. 先根据现有行为写“行为规格 + 测试用例”（规格只描述输入输出与边界，不贴上游源码）。
2. 删除旧文件，让 Codex（gpt-6.3-astra）只凭规格写新实现和新测试，禁止它看 git 历史、上游副本和旧测试；不保留上游注释和非公开 API 的标识符。
3. 我逐行审查“行为等价”，保留旧的上游测试作为等价性检查（之后在“测试”块里替换掉）。
4. 不改数据库结构、DataStore 键、序列化格式、版本号；以 GitHub Actions 为准。
在台账显示“上游剩余 = 0”之前，LICENSE（AGPL-3.0）、README 与关于页里的 RikkaHub 署名一律不动。
另外提醒：AGPL 下删署名是否可行，最终还取决于是否真的没有上游代码/资源残留（含图标、文案、git 历史中的派生关系），到最后一步建议用户自己确认。

## 分块与顺序（低风险、自成一体的先做）
| 顺序 | 分块 | 规模（上游相似） | 风险 | 说明 |
|---|---|---|---|---|
| 1 | 小工具函数：app/utils/StringUtils、common/http/AcceptLang | ~250 行（~100%） | 低 | **本次已做**（PR 见下） |
| 2 | 其余 app/utils 纯函数：DiffUtils、EmojiUtils、ComposeExt、UiState、CacheUtil、DatabaseUtil、SoundEffectPlayer、AIIconMatcher | ~500 行（90–100%） | 低 | 纯函数/小封装 |
| 3 | common 模块：cache/*（LruCache、CacheEntry、KeyCodec、FileIO、PerKeyFileCacheStore）、http/Request、http/SSE、JsonExpression | ~800 行（~100%） | 低-中 | PerKeyFileCacheStore 写缓存文件，必须保持文件格式；JsonExpression 要先补测试 |
| 4 | ai 模块工具：ai/util/SSE、KeyRoulette、core/Reasoning、core/Tool | ~260 行（85–100%） | 低-中 | KeyRoulette 影响多 key 轮换 |
| 5 | trace-cli（调试用 TS 小工具） | ~460 行（99%） | 低 | 不进 App |
| 6 | ui/hooks：Debounce、SharedPreferences、ChatInputState、TTS、ASR | ~1000 行（73%） | 中 | SharedPreferences 键名不能变 |
| 7 | ui/theme：各配色主题、Color.kt | ~3800 行（67%） | 中（视觉） | 颜色值必须一致，否则用户看得出 |
| 8 | speech 模块（ASR/TTS 各家适配） | ~4100 行（94%） | 中 | TTSProviderSetting 是序列化设置，字段名/格式不能变；按厂商一个个换 |
| 9 | search 模块（Exa、Tavily、Firecrawl、豆包等） | ~3700 行（75%） | 中 | SearchService 设置是序列化格式；按服务商一个个换 |
| 10 | oauth 模块 | ~760 行（99%） | 中 | MCP 登录流程，需仔细测 |
| 11 | ui/components（BuiltinToolUIs、ChainOfThought、HighlightCodeBlock、UIAvatar…） | ~3.2 万行（51%） | 中（视觉） | 外观必须一致，一页一页来 |
| 12 | ui/pages（PromptPage、SettingMcpPage、ImgGenPage、SettingThemePage、DebugPage…） | ~5.9 万行（49%） | 中（视觉） | 同上 |
| 13 | web 服务端（app/web/*）+ web-ui 前端 | ~1.5 万行（77–95%） | 中 | web-ui 几乎全是上游，量大，可整体重写 |
| 14 | ai 模块各家 Provider（Claude、OpenAI、Google 流解码、Message.kt） | ~1.5 万行（55%） | 高 | Message.kt 是聊天记录序列化格式；Provider 影响所有对话 |
| 15 | workspace 模块（Rootfs、终端 pty） | ~2000 行（77%） | 高 | 涉及用户工作区文件 |
| 16 | 数据层：data/db（Room 实体、迁移）、data/datastore（设置迁移、DefaultProviders）、data/sync（WebDAV/S3 备份、导入）、data/export、data/files、data/repository、data/model | ~1.5 万行（35–100%） | **高** | 数据库结构、DataStore 键、备份恢复格式，一点都不能变；最后做，且每步要迁移/恢复测试 |
| 17 | 资源与资产（82 个与上游相同的图标/xml/字体）、文案字符串 | — | 中 | 换图标会被用户看到，要先给用户看 |
| 18 | 旧的上游测试（StringUtilsTest、DiffUtilsTest、VersionTest、Migration 测试等） | — | 低 | 对应模块换完后，用新测试替换 |
| 最后 | 确认台账上游剩余为 0 → 再讨论 LICENSE/署名 | — | — | 由用户决定 |

## 台账（模块级，随每个 PR 更新）
状态：upstream = 仍基本是上游；mixed = 已大改但有上游成分；rewritten = 已洁净室重写。

### 已完整重写（rewritten）
| 文件 | PR | 备注 |
|---|---|---|
| app/src/main/java/com/clma/app/utils/StringUtils.kt | 块 1 | 公开 API 不变；新测试 StringUtilsSpecTest |
| common/src/main/java/com/clma/common/http/AcceptLang.kt | 块 1 | 公开 API 不变（去掉了无人调用的调试 main()）；新测试 AcceptLanguageBuilderTest |
| app/src/main/java/com/clma/app/utils/DiffUtils.kt | 块 2 | 公开 API 与行为不变；新测试 DiffUtilsSpecTest（保留原 DiffUtilsTest 作等价检查） |
| app/src/main/java/com/clma/app/utils/EmojiUtils.kt | 块 2 | 公开 API 与行为不变；新测试 EmojiUtilsSpecTest |
| app/src/main/java/com/clma/app/utils/ComposeExt.kt | 块 2 | 公开 API 与行为不变；新测试 ComposeExtSpecTest（仅 toCssHex） |
| app/src/main/java/com/clma/app/utils/UiState.kt | 块 2 | 公开 API 与行为不变；新测试 UiStateSpecTest |
| app/src/main/java/com/clma/app/utils/CacheUtil.kt | 块 2 | 公开 API 与行为不变；新测试 SimpleCacheSpecTest |
| app/src/main/java/com/clma/app/utils/SoundEffectPlayer.kt | 块 2 | 公开 API 与行为不变；新测试 无（依赖 Android SoundPool，靠编译与人工审查） |
| app/src/main/java/com/clma/app/utils/AIIconMatcher.kt | 块 2 | 公开 API 与行为不变；新测试 AIIconMatcherSpecTest（保留原 ModelIconMatcherTest 作等价检查） |
| common/src/main/java/com/clma/common/cache/CacheEntry.kt | 块 3 / #727 | 含文件用的序列化器，磁盘格式不变 |
| common/src/main/java/com/clma/common/cache/FileIO.kt | 块 3 / #727 | internal，原子写行为不变 |
| common/src/main/java/com/clma/common/cache/KeyCodec.kt | 块 3 / #727 | 文件名编码不变 |
| common/src/main/java/com/clma/common/cache/LruCache.kt | 块 3 / #727 | 新测试 LruCacheCharacterizationTest（先在旧实现上跑通） |
| common/src/main/java/com/clma/common/cache/PerKeyFileCacheStore.kt | 块 3 / #727 | 磁盘格式不变；格式兼容测试 + 旧格式样本 cache-fixtures |
| common/src/main/java/com/clma/common/http/Request.kt | 块 3 / #727 | 保留原 RequestTest |
| common/src/main/java/com/clma/common/http/SSE.kt | 块 3 / #727 | 公开 API 不变 |
| common/src/main/java/com/clma/common/http/JsonExpression.kt | 块 3 / #727 | 新测试 JsonExpressionCharacterizationTest（先在旧实现上跑通）；保留原 JsonExpressionTest |
| ai/src/main/java/com/clma/ai/util/KeyRoulette.kt | 块 4 | 公开 API 不变；lru_key_roulette.json 格式不变；新测试 KeyRouletteSpecTest（仅 default 随机策略，lru 依赖 Android Context） |
| ai/src/main/java/com/clma/ai/core/Reasoning.kt | 块 4 | 序列化名称不变；新测试 ReasoningLevelSpecTest |
| ai/src/main/java/com/clma/ai/core/Tool.kt | 块 4 | 公开 API 与序列化注解不变（文件本身几乎只有声明） |

### 仍含上游代码（按模块，数字为当前快照）
| 模块 | 文件数 | 行数 | 上游占比 | ≥80% 上游的文件数 |
|---|---|---|---|---|
| app/ui/pages | 203 | 58920 | 49% | 32 |
| app/ui/components | 179 | 32018 | 51% | 55 |
| web-ui | 116 | 13462 | 95% | 108 |
| app/data/ai | 258 | 43345 | 20% | 17 |
| ai | 70 | 14715 | 55% | 24 |
| speech | 39 | 4150 | 94% | 37 |
| search | 27 | 3739 | 75% | 18 |
| app/ui/theme | 30 | 3832 | 67% | 11 |
| app/data/sync | 25 | 3873 | 61% | 8 |
| app/service | 52 | 13757 | 15% | 1 |
| app/data/db | 72 | 4100 | 44% | 21 |
| app/utils | 36 | 3142 | 51%→约 47%→约 25% | 16→15→8 |
| workspace | 13 | 2006 | 77% | 6 |
| app/web | 19 | 1747 | 77% | 10 |
| app/data/datastore | 35 | 3657 | 35% | 5 |
| common | 21 | 1824 | 60%→约 54% | 14→13 |
| document | 71 | 6623 | 15% | 5 |
| app/data/files | 8 | 1655 | 56% | 3 |
| app/data/repository | 10 | 1414 | 62% | 3 |
| oauth | 5 | 758 | 99% | 5 |
| app/ui/hooks | 18 | 996 | 73% | 12 |
| app/data/model | 10 | 748 | 67% | 4 |
| trace-cli | 6 | 458 | 99% | 6 |
| app/di | 5 | 862 | 49% | 1 |
| app/data/provider | 1 | 316 | 96% | 1 |
| app/data/export | 2 | 286 | 100% | 2 |
| app/ui/activity | 4 | 309 | 84% | 2 |
| app 根（RouteActivity 等） | 3 | 1676 | 47% | 0 |
| 资源/assets | 611 | — | 82 个逐字节相同 | — |

基本是 CLmA 自己写的模块（<25%）：browser、workflow、subagent、usage、skills、llama-cpp、local-llm、highlight、gemini、grok、codex、shizuku、automation、reliability、virtualdisplay、agentdef/agentrun、memory、preferences、permissions、secrets、plugins、chatdata、locale-tui、scripts、tools 等。

完成判据：ledger-files.tsv 里没有 upstream / mixed 行（第三方库除外），资源无逐字节相同文件。

## 块 2 记录
- 重写：DiffUtils、EmojiUtils、ComposeExt、UiState、CacheUtil、SoundEffectPlayer、AIIconMatcher（均为 app/utils，Codex gpt-6.3-astra 按行为规格洁净室重写）。
- 跳过：DatabaseUtil.kt。它在启动时用反射修改 android.database.CursorWindow 的静态字段来放大数据库游标窗口，和数据库读取直接相关；而且只有约 20 行，其中一半是注释掉的旧代码，重写收益小、风险不对称。留到数据层（高风险）阶段再处理。
- 审查修正：EmojiUtils 缺 "emojis" 字段时的异常类型改回原来的（!! 而不是 getValue）；SimpleCache 过期删除改回原来的无条件 remove(key)。

## 块 3 记录（PR #727）
- 重写（手写，未用 Codex）：common 模块 CacheEntry、FileIO、KeyCodec、LruCache、PerKeyFileCacheStore、http/Request、http/SSE、JsonExpression。公开 API 不变，缓存文件格式不变。
- 做法：先提交特征测试（LruCacheCharacterizationTest、JsonExpressionCharacterizationTest、PerKeyFileCacheStoreFormatCompatTest 及 cache-fixtures 样本）。样本是按旧实现的格式手工写出的，不是运行旧实现导出的（本机不编译）。这些测试在旧实现上由 CI 跑过：缓存相关测试全部通过；JsonExpression 测试有两处是我自己写错的预期（字段名 x 会被当成乘号；数组文本），改正后其余断言均通过。之后才替换实现。
- 说明：PerKeyFileCacheStore 和 KeyCodec 目前没有任何调用方（rg 全仓只在自身和测试中出现）。因为它们读写持久化的缓存文件，按“涉及持久化数据的不删”规则保留并重写，没有删除。
- 删除：无。

## 三个上游的归属分析（2026-12-16）
README 写明的来源链：rikkahub/rikkahub → ExTV/rikkahub-agent → wuyhong715/rikkahub-agent-pure → CLmA。
用户确认：agent-pure 里由 C2CWL（作者 C2CWL，邮箱 288448820+C2CWL@users.noreply.github.com 或 LuChen.687@proton.me）新增的代码属于用户自己，不需要重写。

方法：下载三个上游当天的源码包，按内容相似度比较（同路径行重合比例、全仓行出现比例，取较大者）。归属规则：
- 与三个上游的最高相似度 < 30% → own/CLmA（CLmA 自己写的或已重写）。
- 否则，若与 rikkahub 相似度 ≥ 30% → rikkahub；否则若与 rikkahub-agent ≥ 30% → rikkahub-agent；否则 → agent-pure。
- 在 agent-pure 的提交记录（GitHub API，共 3794 个提交，其中 C2CWL 作者的提交 67 个）里，由 C2CWL 的非合并提交新增、且今天仍在 CLmA 中的文件 → user-owned(C2CWL)。
局限：这是按文件的粗略归属。C2CWL 在 agent-pure 里还修改过约 95 个别人写的文件，这些文件里用户写的部分没有单独拆出来，仍按文件整体归属。相似度会被通用代码（样板代码）抬高。逐文件结果见工作目录 /workspace/clma-rewrite-1216-notes/ledger-lineage.tsv。

| 归属 | 文件数 | 行数 | 是否需要重写 |
|---|---|---|---|
| rikkahub | 825 | 约 17.9 万 | 需要 |
| rikkahub-agent | 638 | 约 12.0 万 | 需要 |
| agent-pure（非 C2CWL） | 232 | 约 3.6 万 | 需要 |
| user-owned(C2CWL) | 54 | 约 0.6 万 | 不需要 |
| own/CLmA | 658 | 约 6.4 万 | 不需要 |

之前只和 rikkahub 比较时，rikkahub-agent 和 agent-pure 新增的代码大多被算成了“自己写的”，所以这次上游范围明显变大。

### user-owned(C2CWL) 文件
- app/src/main/java/com/clma/app/data/ai/StreamRetryRollback.kt
- app/src/main/java/com/clma/app/data/ai/tools/local/SecretTools.kt
- app/src/main/java/com/clma/app/data/datastore/LoadingIndicatorStyle.kt
- app/src/main/java/com/clma/app/data/datastore/PopupMenuStyle.kt
- app/src/main/java/com/clma/app/data/datastore/ToolCallStyle.kt
- app/src/main/java/com/clma/app/data/secrets/AgentSecretsStore.kt
- app/src/main/java/com/clma/app/service/ConversationSteers.kt
- app/src/main/java/com/clma/app/ui/components/message/ChatMessagePartVisibility.kt
- app/src/main/java/com/clma/app/ui/components/message/ChatMessageStepCollapse.kt
- app/src/main/java/com/clma/app/ui/components/message/MessageActionsStyle.kt
- app/src/main/java/com/clma/app/ui/components/message/ToolCallPresentation.kt
- app/src/main/java/com/clma/app/ui/components/message/UsageLineStyle.kt
- app/src/main/java/com/clma/app/ui/components/message/WallpaperContrastPlate.kt
- app/src/main/java/com/clma/app/ui/components/richtext/HtmlEntities.kt
- app/src/main/java/com/clma/app/ui/components/ui/CleanPanel.kt
- app/src/main/java/com/clma/app/ui/components/ui/ExpressiveMenu.kt
- app/src/main/java/com/clma/app/ui/components/ui/FrostedPlate.kt
- app/src/main/java/com/clma/app/ui/components/ui/FrostedPlateSpec.kt
- app/src/main/java/com/clma/app/ui/components/ui/LoopPhase.kt
- app/src/main/java/com/clma/app/ui/components/ui/PercentSlider.kt
- app/src/main/java/com/clma/app/ui/components/ui/SettingSlider.kt
- app/src/main/java/com/clma/app/ui/pages/chat/CleanTopBar.kt
- app/src/main/java/com/clma/app/ui/pages/chat/DrawerFrost.kt
- app/src/main/java/com/clma/app/ui/pages/chat/TopBarInfo.kt
- app/src/main/java/com/clma/app/ui/pages/setting/SettingSecretsPage.kt
- app/src/main/java/com/clma/app/ui/pages/setting/SettingsHubCatalog.kt
- app/src/main/java/com/clma/app/ui/theme/FontScale.kt
- app/src/main/java/com/clma/app/ui/theme/GlobalFont.kt
- app/src/main/java/com/clma/app/utils/ErrorExplainer.kt
- app/src/test/java/com/clma/app/data/ai/StreamRetryRollbackTest.kt
- app/src/test/java/com/clma/app/data/datastore/DisplaySettingCleanLayoutTest.kt
- app/src/test/java/com/clma/app/data/datastore/DisplaySettingDrawerCapsulesTest.kt
- app/src/test/java/com/clma/app/data/datastore/DisplaySettingFoldProcessNarrationTest.kt
- app/src/test/java/com/clma/app/data/datastore/DisplaySettingToolCallStyleTest.kt
- app/src/test/java/com/clma/app/data/datastore/LoadingIndicatorStyleTest.kt
- app/src/test/java/com/clma/app/data/datastore/ResolveChatModelTest.kt
- app/src/test/java/com/clma/app/data/datastore/SettingsReadBackCoverageTest.kt
- app/src/test/java/com/clma/app/data/model/AssistantBackgroundModeSerializationTest.kt
- app/src/test/java/com/clma/app/data/model/ConversationUpdateCurrentMessagesTest.kt
- app/src/test/java/com/clma/app/service/ChatModelResolutionParityTest.kt
- app/src/test/java/com/clma/app/service/HandleSignalTest.kt
- app/src/test/java/com/clma/app/ui/components/message/CapsuleToolIconPackTest.kt
- app/src/test/java/com/clma/app/ui/components/message/MessageActionsStyleTest.kt
- app/src/test/java/com/clma/app/ui/components/message/ThinkingStepsCollapsedVisibleCountTest.kt
- app/src/test/java/com/clma/app/ui/components/message/UsageLineStyleTest.kt
- app/src/test/java/com/clma/app/ui/components/richtext/HtmlEntitiesTest.kt
- app/src/test/java/com/clma/app/ui/components/ui/FrostedPlateSpecTest.kt
- app/src/test/java/com/clma/app/ui/components/ui/GlassAppearanceTest.kt
- app/src/test/java/com/clma/app/ui/components/ui/LoopPhaseTest.kt
- app/src/test/java/com/clma/app/ui/pages/assistant/detail/BackgroundModeSelectorVisibilityTest.kt
- app/src/test/java/com/clma/app/ui/pages/chat/CleanLayoutTopBarTest.kt
- app/src/test/java/com/clma/app/ui/pages/chat/CleanTopBarTokenFormatTest.kt
- app/src/test/java/com/clma/app/ui/pages/chat/DrawerFrostTest.kt
- app/src/test/java/com/clma/app/ui/theme/FontScaleTest.kt

agent-pure 里 C2CWL 新增、但 CLmA 已删除的文件（悬浮球相关、SparkleLoading、ShimmerLoading 等）不列入。

### 分工（2026-12-16 起）
其他协作者负责 speech + trace-cli、search + oauth、ui/hooks + ui/theme，他们的台账写在 docs/rewrite-ledger/<chunk>.md，之后合并进本文件。
从块 3 起改为手写，不再用 Codex；流程不变：先写行为规格和测试，再写新实现，保留旧测试作等价检查，不改持久化格式。没有调用方的死代码直接删除（涉及持久化数据或迁移/备份恢复的除外），删除项在 PR 说明和台账里标为 removed。

## 块 4 记录
- 重写（手写）：ai/util/KeyRoulette.kt、ai/core/Reasoning.kt、ai/core/Tool.kt。
- 删除（removed）：ai/src/main/java/com/clma/ai/util/SSE.kt（SSEEventSource）。rg 全仓（含 xml、pro、json、测试）只在该文件自身出现；各 Provider 用的是 okhttp 自带的 EventSources.createFactory，common/http/SSE.kt 的 sseFlow 也用 okhttp 的工厂。它不读写持久化数据。
- 其他协作者的台账：docs/rewrite-ledger/ 下的 search-oauth.md、speech.md、ui-hooks-theme.md，之后再合并进本文件。

## 页面与零散文件 第 A 批
- 重写（手写）：common/http/Json.kt、common/cache/CacheStore.kt、common/android/ContextUtil.kt、setting/SettingConnectorsPage.kt、setting/SettingColorModePage.kt、setting/SettingPreferencesNotificationPage.kt、share/handler/ShareHandlerPage.kt。公开 API 与界面不变。
- document/src/main/java/com/artifex/mupdf/fitz/*：MuPDF（Artifex）第三方 JNI 绑定，带 Artifex 版权头，不是 RikkaHub 代码，不重写，按其自身许可证保留。

## 页面第 B 批
- 重写（手写）：setting/SettingModelPromptPage.kt、setting/SettingPermissionsPage.kt、setting/SettingNotificationsPage.kt、setting/SettingVM.kt（构造参数不变）、extensions/PromptVM.kt、extensions/QuickMessagesVM.kt、share/handler/ShareHandlerVM.kt。界面与存储行为不变。
- 暂跳过：common/cache/SingleFileCacheStore.kt（带加密和旧明文缓存迁移，属持久数据相关，接近数据层）。

## 页面与文档解析 第 B 批
- 重写（手写）：document/PdfParser.kt、document/EpubParser.kt。公开函数、输出文字格式（页眉 "---Page N:"、截断提示、EPUB 错误提示）不变；已有 EpubParserTest 作为等价检查。

## 页面与文档解析 第 C 批
- 重写（Codex gpt-6.3-astra 起草，已人工逐个核对 diff）：document/DocxParser.kt、document/PptxParser.kt、common/js/QuickJSFetch.kt、developer/DeveloperVM.kt、setting/PowerSavingCard.kt。
- 人工修正：PptxParser 幻灯片恢复按编号排序；DeveloperVM 两个函数恢复返回 Unit。

## 页面第 D 批
- 重写（Codex gpt-6.3-astra 起草，已人工逐个核对 diff）：developer/DeveloperPage.kt、stats/StatsFormat.kt、stats/StatsCallsChart.kt、stats/StatsDailyChart.kt、assistant/AssistantReorder.kt、setting/SettingFontPreviews.kt。公开 API、格式化结果和界面不变。

## 页面第 E 批
- 重写（Codex gpt-6.3-astra 起草，已人工逐个核对 diff）：chat/WallpaperContrast.kt、chat/ChatAutoFollow.kt、chat/MeshGradientBackground.kt、chat/DrawerModeToggle.kt、setting/shizuku/SettingShizukuPage.kt。常量值、分支顺序、动画和界面不变。

## 页面第 F 批
- 重写（Codex gpt-6.3-astra 起草，已人工逐个核对 diff）：chat/Background.kt、setting/SettingsSearchPage.kt、gettingstarted/GettingStartedPage.kt。公开 API、偏好键 GETTING_STARTED_SEEN_KEY、界面与跳转不变。

## 页面第 G 批
- 重写（Codex gpt-6.3-astra 起草，已人工逐个核对 diff）：setting/SettingAboutPage.kt（仓库与许可证链接保留）、setting/SettingAccessibilityPage.kt、setting/SettingPreferencesUIPage.kt、setting/SettingChatLayoutPage.kt、extensions/QuickMessagesPage.kt。公开 API、界面与设置写入不变。

## 页面第 H 批
- 重写（Codex gpt-6.3-astra 起草，已人工逐个核对 diff）：translator/TranslatorVM.kt、translator/TranslatorPage.kt、setting/SettingPreferencesGeneralPage.kt、setting/SettingToolApprovalsPage.kt。公开 API、偏好键、界面与设置写入不变。

## 页面与零散文件：进度与剩余（2026-12-17 暂停时）
- 已进 main：第 A–G 批（#744、#749、#750、#751、#752、#754、#760）。
- 第 H 批（本 PR）：translator/TranslatorVM.kt、translator/TranslatorPage.kt、setting/SettingPreferencesGeneralPage.kt、setting/SettingToolApprovalsPage.kt。
- 剩余可做的低/中风险页面（未开始）：extensions/PromptPage.kt、extensions/skills/*、log/LogPage.kt、log/ContextOperationLogPage.kt、setting/SettingFontsPage.kt、setting/SettingFloatingBallPage.kt、setting/SettingFilesPage.kt、setting/SettingPluginsPage.kt、setting/SettingSubAgentsPage.kt、setting/SettingSearchDetailPage.kt、setting/SettingPreferencesNetworkPage.kt、setting/SettingPreferencesThemePage.kt、setting/SettingThemePage.kt、setting/SettingRuntimePage.kt、setting/doctor/*、setting/scheduledjobs/*、stats/StatsPage.kt、imggen/*、videogen/*、assistant/AssistantPage.kt、assistant/detail 中不涉及数据层的页面、home/HomePage.kt、search/SearchPage.kt、chat 中的辅助文件（DrawerStyles、ChatMessageJumper 等），以及 common 里剩余的 Logging、JsonExpression、Request、SSE、cache 其余文件（SingleFileCacheStore 除外）。
- 暂跳过（高风险或数据层/备份相关，需先报告）：backup/*、chat/ChatPage.kt、ChatList、ChatVM、Export、workspace/*、setting/components 的各 Provider 配置、SettingProviderPage/SettingProviderDetailPage、debug/DebugVM、HistoryVM、FavoriteVM、common/cache/SingleFileCacheStore.kt。
- 不属于本分工：ui/components、ui/hooks、ui/theme、web/web-ui、webview/WebViewPage.kt、speech、search 模块。
- document/src/main/java/com/artifex/mupdf/fitz/* 为 MuPDF 第三方绑定，不重写。
