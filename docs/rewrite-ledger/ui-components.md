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

## 第 11 个 PR（用 Codex gpt-6.3-astra 改，人工逐个核对 diff）
| 文件 | 处理 | 说明 |
|---|---|---|
| ai/ChatAttachmentPicker.kt | 重写 | 大小上限、HEIF 转换、临时文件清理、取消异常继续抛出不变；拆出 internal exceedsAttachmentLimit |
| ai/FilesPicker.kt | 重写 | 工作区切换时清空 cwd 的逻辑不变 |
| ai/McpPicker.kt | 重写 | 开关时仍清掉已不存在的服务器 id；拆出 internal updatedMcpIds |
| message/ChatMessageActions.kt | 重写 | 底板、朗读过滤顺序不变；拆出 internal messageSpeechText |
| message/ChatMessageCot.kt | 重写 | 分组、旁白折叠、shell 输出收起规则不变 |
| message/ChatMessageNerdLine.kt | 重写 | formatCost 规则不变 |
| message/ChatMessageTurnUsageLine.kt | 重写 | 用时和费用格式不变；拆出 internal turnDurationLabel/turnUsageCostLabel |
| ui/CardGroup.kt | 重写 | 复用 scope、可见项分隔线、显隐动画不变 |
| ui/ErrorCard.kt | 重写 | 5 秒自动关闭、展开详情时暂停不变；拆出 internal errorCardAction |
| ui/HazeGlassStyle.kt | 重写 | 玻璃参数、省电模式退回纯色底板不变 |
| 新增测试 | | PickerRulesTest、MessageFooterRulesTest、ErrorCardActionTest |
