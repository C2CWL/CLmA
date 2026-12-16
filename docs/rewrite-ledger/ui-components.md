# 重写台账：app/ui/components 与 ui/theme/ChatFont.kt

方法：手写（未用 Codex）。先按现有行为写规格，能测的补 JVM 单元测试，再从头实现；公开 API、外观、持久化格式不变。
归属判断：参照 /workspace/clma-rewrite-1216-notes/ledger-lineage.tsv，并用 agent-pure 历史（/workspace/clma-lineage-1216/pure-hist）看作者。
基准：CLmA main @ b44104a。

## 第 1 个 PR（小零件 + ChatFont）
| 文件 | 处理 | 说明 |
|---|---|---|
| nav/BackButton.kt | 重写 | 设置样式下仍交给 SettingsBackButton |
| ui/ConfirmDialog.kt | 重写 | RikkaConfirmDialog 名称保留（其他目录在用） |
| ui/Tooltip.kt | 重写 | |
| ui/ToggleSurface.kt | 重写 | |
| ui/Greeting.kt | 重写 | 按小时选问候语拆成内部函数；新增 GreetingResTest |
| ui/StickyHeader.kt | 重写 | |
| ui/ListSelectableItem.kt | 重写 | |
| ui/QRCode.kt | 重写 | 颜色变化不重建位图的旧行为保留 |
| ui/Form.kt | 重写 | modifier 同时作用于 Row 和左侧 Column 的旧行为保留 |
| ui/Export.kt | 重写 | |
| ui/Tag.kt | 重写 | TagType 枚举项和顺序不变 |
| ui/permission/PermissionManager.kt | 重写 | |
| webview/WebViewLocalAssets.kt | 重写 | 虚拟域名 rikkahub.local 保留；新增 WebViewLocalAssetsSpecTest |
| webview/WebViewContentCache.kt | 重写 | 目录 webview_content、SHA-256 文件名、7 天过期不变；旧测试保留；新增 WebViewContentCacheSpecTest |
| ui/theme/ChatFont.kt | 重写上游部分 | re-ovo 的字体解析部分重写；C2CWL 加的界面字体解析、#724 的 ChatTextScaleScope 聊天字号分离逻辑原样保留 |
| ai/AgentControlCard.kt | 删除 | 全仓 rg 只有定义，无调用（2026-11-05 #217 后不再使用） |
| ui/ViewText.kt | 删除 | 全仓 rg 只有定义和自身预览，无调用 |

## 第 10 个 PR（用 Codex gpt-6.3-astra 改，人工逐个核对 diff）
| 文件 | 处理 | 说明 |
|---|---|---|
| ai/AsrButton.kt | 重写 | 省电模式不脉冲、颜色/动画参数不变；拆出 internal meterSamples |
| ai/AssistantPicker.kt | 重写 | 关闭前先收起面板的逻辑不变；拆出 internal matchesAssistantTags |
| ai/AttachmentChips.kt | 重写 | 删除附件仍先从消息里移除，再按 shouldDeleteFileOnRemove 决定是否删文件；拆出 internal attachmentLabel |
| ai/CompressContextDialog.kt | 重写 | 失败时保持打开并显示错误；拆出 internal compressionTokens |
| ai/ExtensionContent.kt | 重写 | 快捷消息仍没有管理入口 |
| ai/WorkspaceCwdPicker.kt | 重写 | 取消异常继续抛出；拆出 internal pickerRelativePath/pickerAbsolutePath/childDirectory |
| message/ChatMessageEditedFiles.kt | 重写 | 缓存目录 workspace_open/workspace_share 不变；拆出 internal editedFileLocation |
| message/ChatMessageTranslation.kt | 重写 | 语言顺序不变；拆出 internal translationChoices |
| richtext/Mermaid.kt | 重写 | 导出文件名 mermaid_<时间>.png、桥名 AndroidInterface 不变 |
| webview/WebView.kt | 重写 | 控制台最多 64 条、释放顺序不变；拆出 internal needsUrlLoad |
| 新增测试 | | InputComponentLogicTest、EditedPathTest、TranslationChoicesTest、WebRequestTest |
