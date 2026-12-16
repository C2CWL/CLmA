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

## 第 2–8 个 PR（已合并）
| PR | 文件 | 处理 | 说明 |
|---|---|---|---|
| #741 | ai/WorkspaceSelectSheet, message/ChatMessageBranch, ui/DotLoading, miuix/MiuixInlineSearchBar, ui/FloatingWindow, richtext/MathBlock, ui/AppBottomSheet, richtext/DiffView, ui/BackupReminderCard, ui/TagList | 重写 | DotLoading 透明度公式保留；BackupReminderCard 拆出 isBackupReminderDue/daysSinceBackup；新增 DiffStatsSpecTest、BackupReminderDueTest |
| #742 | ui/permission/PermissionTypes, PermissionState, RememberPermissionState, PermissionRationaleDialog, ui/Switch, ui/TTSController, richtext/LatexText, richtext/MarkdownWeb | 重写 | 首次 CI 失败：LatexText 重写时丢了公开的 LatexDrawable，Markdown.kt 编译不过；另外 stripMathDelimiters 与原来的 processLatex 在重复分隔符（如 "$a$b$"）时结果不同。修复后补回 LatexDrawable，stripMathDelimiters 恢复原来的 matches + find 逻辑，补测试 |
| #743 | message/ChatMessageAvatar, message/tools/ToolResultImage, richtext/ZoomableAsyncImage, richtext/WorkspaceImageResolver, ui/ImagePreviewDialog, ui/Favicon, ui/Input | 重写 | isValidNumberInput/parseNumberInput 改为 internal；新增 NumberInputParseTest |
| #745 | message/ChatMessageCopySheet, message/ChatMessageActionsSheet, ai/MessageQueuePanel, ai/VoiceModeRow, ui/ChatActionControls | 重写 | |
| #746 | ui/BitmapComposer, ui/ExtensionSelector | 重写 | |
| #747 | ui/Emoji, ui/Select | 重写 | 新增 EmojiCategoryTabLabelTest |
| #748 | ui/ShareSheet, ui/AIIcon, ui/JsonTree | 重写 | 分享格式 "ai-provider:v1:" + base64 不变；新增 JsonDisplayEscapeTest |

## 第 9 个 PR（本批，用 Codex gpt-6.3-astra 改，人工逐个核对 diff）
| 文件 | 处理 | 说明 |
|---|---|---|
| ai/CropLauncher.kt | 重写 | 临时文件名 crop_output_<时间>.jpg、finally 删除临时文件、错误提示文字不变 |
| ai/completion/ChatCompletionProvider.kt | 重写 | hasSelection 改用 !selection.collapsed，含义相同 |
| ai/completion/WorkspaceCompletionProvider.kt | 重写 | 遍历、缓存 5 秒、打分、排序、取消异常继续抛出均不变；拆出 internal workspaceMentionRange/workspaceScore |
| ai/completion/WorkspaceIgnoreMatcher.kt | 重写 | gitignore 规则解析不变 |
| easteregg/EmojiBurst.kt | 重写 | 物理参数（重力 2500、阻尼、寿命 4 秒等）不变 |
| message/SkillWebviewCard.kt | 重写 | 缓存目录 skill-webview、SHA-256 文件名、临时文件原子改名不变 |
| message/UserMessageCollapse.kt | 重写 | 旧测试保留 |
| message/tools/ToolUI.kt | 重写 | 注册表里的渲染器及顺序不变；拆出 internal formatToolOutput |
| richtext/TextDirectionResolver.kt | 重写 | RTL 区块优先判断保留；旧测试保留 |
| table/DataTable.kt | 重写 | 两遍测量、斑马纹、列宽拉伸不变；拆出 internal stretchColumns；新增 TableWidthsTest |
| ui/BounceOverscroll.kt | 重写 | 阻力、回弹弹簧参数不变 |
| ui/TextArea.kt | 重写 | label 为空时不显示输入框的旧行为保留 |
| 新增测试 | | WorkspaceRulesTest、ToolFormattingTest、TableWidthsTest |

## 跳过
- C2CWL 自己写的：message/ChatMessagePartVisibility, ChatMessageStepCollapse, MessageActionsStyle, ToolCallPresentation, UsageLineStyle, WallpaperContrastPlate, richtext/HtmlEntities, ui/CleanPanel, ExpressiveMenu, FrostedPlate, FrostedPlateSpec, LoopPhase, PercentSlider, SettingSlider, ai/ToolDisplay, ai/ModelProviderChip, ai/ChatConversationSettingsPanel, ai/ChatToolPresetSheet, message/BotVoiceNote, message/ChatMessageTimeline, message/MessageActionFooter, message/ModernTurnUsageChip, message/SecretResultCard, ui/AppAlertDialog, ui/SheetListOverscroll, ui/ThinkingIndicators, update/VersionChangelog
- 图标（规定不碰）：ui/icons/Heart.kt, ui/icons/Reasoning.kt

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

## 第 13 个 PR（用 Codex gpt-6.3-astra 改，人工逐个核对 diff）
| 文件 | 处理 | 说明 |
|---|---|---|
| ai/ModelList.kt | 重写 | 收藏排序拖拽范围、选中项定位、供应商角标跟随、长按进供应商设置不变；拆出 internal pickerSelectionIndex/favoriteMove |
| message/tools/BuiltinToolUIs.kt | 重写 | 19 个内置工具渲染器的标题、摘要、详情不变；屏幕时间格式和搜索参数显示不变；拆出 internal speechExcerpt/usageMinutes/usageDuration/usageTimestamp/searchParameterText |
| 新增测试 | | ModelPickerLogicTest、BuiltinToolLogicTest |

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

## 第 14 个 PR（用 Codex gpt-6.3-astra 改，人工逐个核对 diff）
| 文件 | 处理 | 说明 |
|---|---|---|
| richtext/Markdown.kt | 重写 | 流式前后段拆分、代码块内公式不替换、块级公式换行折叠、引用角标、行内公式拆分、表格复制/导出 CSV 不变；拆出 internal markdownSource/markdownCsv 等 |
| richtext/MarkdownNew.kt | 重写 | HTML 渲染路径：块级公式不折叠空白、数字区间波浪号保护、CSS 解析（rem 仍按 em 后缀处理）、进度条、任务列表不变；拆出 internal markdownCss/htmlProgressFraction |
| 新增测试 | | MarkdownRenderingTest |

## 第 12 个 PR（用 Codex gpt-6.3-astra 改，人工逐个核对 diff）
| 文件 | 处理 | 说明 |
|---|---|---|
| ai/SearchPicker.kt | 重写 | 卡片/胶囊/按钮三种入口共用面板；开关状态判断不变；拆出 internal searchIndicatorActive |
| message/ChatMessageReasoning.kt | 重写 | 流式预览、200ms 计时、旁白展开阈值不变；拆出 internal reasoningToggle/narrationHeading/narrationNeedsDetails |
| message/tools/WorkspaceToolUIs.kt | 重写 | 编辑/读取/写入/Shell 的摘要和详情、运行中快照规则不变；删掉未使用的私有 long()；拆出 internal shellCaption/shellExcerpt/workspaceLanguage |
| richtext/HighlightCodeBlock.kt | 重写 | 折叠 10 行、行号、保存后缀、预览按钮不变；拆出 internal codeFileSuffix |
| richtext/SimpleHtmlBlock.kt | 重写 | 标签渲染、CSS 颜色、进度条宽度、表格表头规则不变；链接仍只存注解不响应点击；拆出 internal htmlProperties/htmlProgress |
| ui/ChainOfThought.kt | 重写 | 折叠只显示尾部若干步、forceExpanded、时间线不变；拆出 internal visibleChainSteps |
| ui/UIAvatar.kt | 重写 | 选图复制到临时文件再裁剪、失败时直接裁剪原图、SHA-1 色相不变；拆出 internal avatarHue |
| 新增测试 | | ComponentRulesTest |
