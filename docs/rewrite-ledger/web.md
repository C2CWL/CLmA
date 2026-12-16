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
