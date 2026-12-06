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
