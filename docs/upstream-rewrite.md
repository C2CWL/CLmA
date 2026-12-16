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
