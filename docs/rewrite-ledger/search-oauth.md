# 重写台账：search 与 oauth 模块

负责范围只有 `search/` 和 `oauth/` 两个模块。总计划见 `docs/upstream-rewrite.md`（块 9、块 10），本文件只记这两块的进度。

方法：先按现有行为写规格和新测试，再从头写新实现（不逐行翻译旧代码、不保留上游注释和非公开标识符）；旧测试保留作等价检查。公开 API 不变；任何持久化/线上格式（@Serializable 类名、@SerialName、字段名、默认值、多态判别名、重定向地址、通知渠道 id）一律不变。

## oauth（块 10）

| 文件 | 状态 | 说明 |
|---|---|---|
| oauth/src/main/java/com/clma/oauth/OAuthAuthorizationLauncher.kt | rewritten | 公开 API 不变 |
| oauth/src/main/java/com/clma/oauth/OAuthHttpClient.kt | rewritten | 公开 API、请求参数顺序、注册 JSON（字段名/默认值/省略 null）、错误信息格式均不变；新测试 OAuthHttpClientSpecTest |
| oauth/src/main/java/com/clma/oauth/OAuthCallbackForegroundService.kt | rewritten | 类名（清单里登记）、通知渠道 id `oauth_callback`、通知 id 24001 不变；内部 intent action 改成 com.clma 前缀（未导出、无人读取） |
| oauth/src/main/java/com/clma/oauth/OAuthLoopbackCallbackServer.kt | rewritten | 重定向地址仍是 `http://localhost:<端口><路径>`、只绑 127.0.0.1；400/409/200 判定与回调内容不变；浏览器结果页改为自写的同风格页面（文字不变）；新测试 OAuthLoopbackCallbackServerSpecTest |
| oauth/src/test/.../OAuthHttpClientTest.kt、OAuthLoopbackCallbackServerTest.kt | upstream（保留） | 作等价检查，块 18 再换 |
| oauth/build.gradle.kts、AndroidManifest.xml、res/* | 未动 | 构建配置与资源，块 17/最后一轮处理 |

令牌的保存（McpOAuthCoordinator、设置里的 oauth 字段）在 app 模块，不属于本块，没有改。
