# 重写台账：web 服务端与 web-ui 前端（块 13）

负责范围：`app/src/main/java/com/clma/app/web/**`、`web/` 模块、`web-ui/`。总计划见 `docs/upstream-rewrite.md`（块 13），本文件只记这一路的进度。

方法：先按现有行为写规格和新测试，再从头写新实现（不逐行翻译）。HTTP/API 约定（路由、JSON 字段名、状态码、错误文字、SSE 事件名、鉴权、端口、只绑 127.0.0.1）一律不变；界面表现不变。

## 归属判断
- 按 git blame：web 相关文件基本是上游作者（RE、re-ovo、ExTv）写的；C2CWL 的行多为包名改成 com.clma、安全加固等。
- C2CWL 自己写的文件（跳过）：WebAuthenticationPolicy.kt、WebMessageInput.kt、dto/WebInputPart.kt、dto/WebSettingsSnapshot.kt、routes/WebFileAccess.kt、web-ui/app/components/workbench/preview-policy.ts、web-ui/app/lib/message-input.ts、web-ui/tests/web-trust-boundaries.test.ts。

## 13a 服务端小文件
| 文件 | 状态 | 说明 |
|---|---|---|
| app/.../web/Exceptions.kt | rewritten | 5 个异常类和对应状态码不变 |
| app/.../web/routes/RouteUtils.kt | rewritten | "Missing x" / "Invalid x" 错误文字不变 |
| app/.../web/routes/ConversationDiff.kt | rewritten | 单节点差异判断规则不变 |
| app/.../web/routes/AIIconRoutes.kt | rewritten | /api/ai-icon 参数、缓存头、类型、兜底 SVG 内容不变 |
| web/src/main/java/com/clma/app/web/Entry.kt | rewritten | 127.0.0.1、压缩/SSE/默认头、静态单页应用不变 |
| web/src/test、web/src/androidTest 的 Example 模板测试 | 已删除 | 模板废测试 |

新测试：app/src/test/.../web/WebServerSmallSpecTest.kt

## 13b 服务端路由、API 模块、服务管理
| 文件 | 状态 | 说明 |
|---|---|---|
| routes/FolderRoutes.kt、EventsRoutes.kt、SettingsRoutes.kt、FilesRoutes.kt | rewritten | 路由、参数、状态码、响应体、错误文字、SSE 事件名、文件安全头、MIME 判定不变 |
| WebApiModule.kt | rewritten | 鉴权流程不变；JWT 的 issuer/audience/subject/realm 字符串保持原值（改了会让已登录的网页端掉线）；登录令牌存浏览器 |
| WebServerManager.kt | rewritten | WebServerState 字段、startId 语义、错误文字、端口检查不变 |
| dto/WebDto.kt | 只重写了转换函数 | 里面的 @Serializable 数据类是和 web-ui 的 JSON 约定，类名、字段名、默认值原样保留 |

新测试：WebRoutesSpecTest

## 13c 会话路由
| routes/ConversationRoutes.kt | rewritten | 全部会话接口和 /stream SSE 行为不变 |

## 13d–13k web-ui
- 13d：lib/clipboard、display、error、export-markdown、type-guards、utils；hooks/use-mobile、use-picker-popover、use-current-assistant；stores 及 slices
- 13e：services/api.ts、services/events.ts（localStorage 键 rikkahub:web-auth、事件名 rikkahub:web-auth-required 不变）
- 13f：hooks/use-conversation-list、use-folders、use-current-model
- 13g：web-auth-gate、theme-provider、custom-theme-dialog、workbench/code-preview-language、workbench-context（主题相关 localStorage 键 vite-ui-theme* 不变）
- 13h：message 下的 text 以外的简单部件（reasoning、image、document、audio、video）和 chat-message-annotations；text-part 太小，未改
- 13i：extended/infinite-scroll-area、ui/ai-icon、ui/sonner
- 13j：删除无人引用的 ui 组件：spinner、alert、button-group、context-menu、empty、input-group、item、progress、slider、toggle-group、toggle（rg 确认无引用，typecheck 和前端构建通过）
- 13k：root.tsx、i18n.ts（localStorage 键 lang 不变）、copy.ts

本地检查：web-ui 的 pnpm typecheck、pnpm build、tsx 测试 tests/*.test.ts 均通过（前端检查，不是 Android 编译）。

## 13l–13o web-ui（用 Codex CLI gpt-6.3-astra 重写，逐个 diff 人工核对）
- 13l：ui 下的 skeleton、textarea、typing-indicator、input、separator、checkbox、switch、badge、button、card、avatar、ui-avatar、tooltip、scroll-area、popover、resizable、dialog、drawer、sheet、select、dropdown-menu；input/picker-error-alert；message/parts/text-part；message/index.ts；stores（app-store、index、chat-input、settings、slices/types）；routes.ts、routes/home.tsx、routes/c.$id.tsx
- 13m：conversation-quick-jump、conversation-search-button、extended/conversation、input/mcp-picker、input/reasoning-picker、input/search-picker、markdown/markdown、message/chain-of-thought、message/chat-message-avatar-row、message/message-part、message/parts/reasoning-step-part、workbench/workbench-host
- 13n：input/model-list、message/chat-message、input/extension-picker
- 13o：markdown/code-block、message/parts/tool-part、types/helpers.ts
- 导出名称、props、className、翻译键、请求路径和 JSON 字段核对无变化；web-ui 的 pnpm typecheck、pnpm build、tsx 测试通过（前端检查，不是 Android 编译）。
- 13p：input/chat-input、ui/sidebar
- 13q：conversation-sidebar、routes/conversations（C2CWL 写的附件/编辑相关代码保留）

## 跳过不改
- C2CWL 自己写的：WebAuthenticationPolicy.kt、WebMessageInput.kt、dto/WebInputPart.kt、dto/WebSettingsSnapshot.kt、routes/WebFileAccess.kt、workbench/preview-policy.ts、lib/message-input.ts、tests/web-trust-boundaries.test.ts
- lib/files.ts：大部分是 C2CWL 写的文件访问/鉴权逻辑，跳过
- types/*.ts：只是类型声明，对应和 app 之间的 JSON 约定，原样保留
- logo.tsx：logo 图形，按图标/图片规则跳过
- vite.config.ts、react-router.config.ts、web/build.gradle.kts：构建配置，跳过

## 进度
- 已合并：13a PR #739（cbc05f133）、13b PR #755（a8b9feb6f）、13c PR #758（607726723）
- 13d–13k：PR #763（2e6523a09，12-17 00:59 韩国时间）
- 13l–13n：PR #765（787a6cfc4，12-17 01:23 韩国时间）
- 13o–13q：最后一批 PR（本台账随这一批提交）
- web 服务端和 web-ui 的上游代码已全部处理完（跳过的文件见上）。
