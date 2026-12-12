# CLmA 上游兼容检查

这个工具独立于 App，只读取仓库源码及公开发行元数据，不登录、不下载或执行客户端、不修改版本号、不提交或发布任何东西。

- **GitHub 手动检查**：进 Actions → **上游兼容检查** → **Run workflow**。合进默认分支后，GitHub 也会在每周一 09:17（UTC+8，实际启动可能延迟）运行，结果在该次运行的 Summary。PR 只运行离线单元测试。
- **本地手动检查**：在仓库根目录用 Python 3.9+ 运行 `python3 tools/upstream_compat/check.py`。可选 `--provider codex|antigravity|grok` 或 `--format json`。某家检查失败时仍输出其余结果，并返回非零退出码。无需安装额外依赖。
- **版本来源**：Codex 使用 OpenAI GitHub 最新正式发布；反重力使用 Google Hub 更新日志；Grok 使用 xAI 官方安装器的 stable 版本指针（该指针只有版本号，没有发行说明）。

## 有新版后怎么核对转换

1. 看报告的模型列表、流式回复、工具调用、认证提示。关键词只取最新一版的发行说明，可能漏掉中间版本或引入误报；请再查看对应上游原文。没有说明或没有关键词都不代表兼容。
2. 在 Android 开发环境运行现有回归。下面的命令不生成 APK，覆盖 CLmA 已有的适配样例，包括反重力的模型清单、请求和事件转换；Codex 和 Grok 的既有测试重点是账号、授权或错误场景，不能替代完整的协议样例。
   ```sh
   ./gradlew :app:testClmaUnitTest \
     --tests 'com.clma.app.data.codex.*' \
     --tests 'com.clma.app.data.gemini.*' \
     --tests 'com.clma.app.data.grok.*'
   ```
3. 有明确文档和可公开的响应样例时，给对应适配器补回归并单独开 PR。样例不要放令牌、账号信息、聊天正文。没有新协议样例则保持「未验证」；登录和订阅权限仍以对应真实账号的验证为准。

## 独立发布已验证的反代配置

自动配置只更新 Codex、反重力、Grok 的客户端版本标识，不更新接入代码、请求地址、权限或账号。支持它的首个 APK 必须使用受信任的公开签名密钥构建；已有 APK 不会自动获得此功能。未内置公钥的构建不会联网检查。

维护者一次性启用：

1. 创建专用 P-256 配置签名密钥，不使用 APK 签名私钥。在仓库 Actions variable `CLMA_PROVIDER_COMPAT_PUBLIC_KEY` 存放公钥 SPKI DER 的标准 Base64。在仅允许 main 发布的 `provider-compat` Actions environment 存放私钥 PEM（secret `CLMA_COMPAT_SIGNING_KEY`）。正式 APK 构建从同一公钥变量读取；本地构建可设同名环境变量。不要在仓库、产物或日志写入私钥。
2. 初始化独立 `provider-compat` 分支的根目录 `v1.txt`，第一行是 `CLMA-PROVIDER-COMPAT/UNINITIALIZED`。该分支只承载文本，不参与应用发版。GitHub Actions 发布权限必须允许更新此分支；不要赋予额外权限。
3. 对至少一个包含此更新器的正式 APK，配置受信任的 HTTPS 兼容验证服务（environment variable `CLMA_COMPAT_VERIFIER_URL`、secret `CLMA_COMPAT_VERIFIER_TOKEN`），并设置 `CLMA_COMPAT_ADAPTER_BASE_SHA` 为该已发布版本的完整提交 SHA。服务必须测试该协议版本的实际已发布适配代码与候选版本，使用专用测试账号，不返回令牌。服务接收 JSON `{protocol,adapter_commit,revision,versions}`，其中 `versions` 的键是 `codex`、`antigravity`、`grok`。只在每家分别通过授权（含刷新）、模型列表、流式文本、工具调用回传后，返回原请求为 `request`，及 `checks` 中上述各键对应的 `{auth,models,stream,tool_calls}` 结果。不能运行或没有对应账号时必须失败，不用旧测试替代。
4. 最后设仓库变量 `CLMA_COMPAT_AUTO_PUBLISH=true`。新版到来后，定时任务自动检测、验证并签名发布。不需要长期开放 PR，也不需要每次手动发配置。没有真实验证服务或校验失败时，不发布。

客户端在联网时每天检查一次固定 HTTPS 地址，使用应用代理，不上传账号或聊天数据。失败或断网时继续使用已验签的缓存，首次没有缓存就用 APK 内置值。签名覆盖协议、递增发布序号和三家版本。回退时只能由维护者重新签发一个更高序号的已验证旧配置；历史签名文件不能覆盖已接受的新配置。接入协议变化若不能兼容旧客户端，必须升级配置格式/更新通道并发新版 APK，不得向旧通道发布不兼容版本。
