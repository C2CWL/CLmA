# 重写台账：app/ui/hooks 与 app/ui/theme

方法：手写（未用 Codex）。先按现有行为写规格和测试，再从头实现；公开 API、SharedPreferences 键名、主题 id/名称/顺序、所有颜色值保持不变。
归属判断：与 agent-pure 各分支逐一比对（包名统一后 diff），并用 git blame 看作者。本范围内没有 C2CWL 作者的文件，除 FontScale.kt、GlobalFont.kt（均为 C2CWL 所写，按用户要求不动）。

## ui/hooks
| 文件 | 处理 | 说明 |
|---|---|---|
| ASR.kt | 重写 | 公开 API 不变；音频焦点、无 key 不建控制器等行为不变 |
| AvatarShape.kt | 重写 | 外观不变 |
| ChatInputState.kt | 重写 | 编辑时的图文交错/重排逻辑不变；新增 ChatInputStateSpecTest |
| ColorMode.kt | 重写 | 键 colorMode / amoledDark 不变；新增 ColorModeSpecTest |
| Debounce.kt | 删除 | useDebounce / useThrottle 全仓无调用 |
| HeroAnimation.kt | 重写 | |
| ImeAutoScroller.kt | 重写 | 两个分支原本完全相同，合并为一个 |
| Lifecycle.kt | 删除 | rememberAppLifecycleState 全仓无调用 |
| PlayStore.kt | 删除 | rememberIsPlayStoreVersion 全仓无调用 |
| Settings.kt | 重写 | |
| SharedPreferences.kt | 重写 | 存储文件名 "rikkahub.preferences" 是已保存数据的位置，必须保留 |
| TTS.kt | 重写 | 去掉从未使用的 scope/currentJob |
| UseAssistant.kt | 重写 | |
| UseEditState.kt | 重写 | |
| ExternalTextSync.kt / SyncedTextField.kt / rememberTextFileExport.kt | 跳过 | CLmA 自己写的（上游没有） |

## ui/theme
（见后续 PR 记录）

### ui/theme（第二个 PR）
| 文件 | 处理 | 说明 |
|---|---|---|
| presets/Sakura、Ocean、Spring、Autumn、Black、Minimal、Claude、Gemini | 重写 | 每个主题改成 35 个 ARGB 数值的表，由新文件 presets/PresetSchemeFactory.kt 组装成 light/dark scheme；id、名称字符串、颜色值不变。Gemini 不在 agent-pure 里，但结构和 Minimal 相同（照 Minimal 改色），一并重写 |
| presets/PresetSchemeFactory.kt | 新增 | 按固定顺序把数值表转成 ColorScheme，未列出的角色保持 Material3 默认 |
| PresetTheme.kt | 重写 | 顺序 sakura, ocean, spring, autumn, black, minimal, claude, gemini 不变；未知 id 回退 sakura |
| CustomTheme.kt | 重写 | 序列化字段名和默认值不变；生成算法参数不变（TONAL_SPOT、默认 spec/platform、对比度 0） |
| 测试 | 新增 | PresetThemeSnapshotTest：替换前从旧代码抓取 8 个主题 × 亮/暗 × 35 个颜色角色，加 id 和顺序，替换后逐一比对 |

### 跳过
| 文件 | 原因 |
|---|---|
| FontScale.kt、GlobalFont.kt | agent-pure 里由 C2CWL 所写，属于用户自己的代码 |
| ChatFont.kt | 底子是 re-ovo 的，但 C2CWL 在 agent-pure 改过，且 CLmA 后来又加了聊天字号分离；任务说明列为跳过 |
| AmoledColorScheme、CodeColor、MiuixBridge、RandomThemeAccent、RememberRandomThemeAccent、SettingsControls、SettingsDesign、SplashTheme、StartupMotion*、StartupSplashGate、VisualStyle | CLmA 自己写的或相似度很低 |

### ui/theme（第三个 PR）
| 文件 | 处理 | 说明 |
|---|---|---|
| Color.kt | 重写 | 扩展色改为 RGB 数值表；新增 ExtendColorsSnapshotTest 对比旧值（亮/暗各 50 色）；CustomColors 行为不变 |
| Theme.kt | 重写 | 主题选择优先级、系统栏图标恢复、形状圆角不变；RikkahubTheme 名称保留（全 App 引用，改名要动其他目录） |
| Type.kt | 重写 | 删掉无人使用的 val base 和一大段注释掉的旧排版；Typography、JetbrainsMono 不变 |
| GoogleSans.kt | 删除 | GoogleSansFlex / ExtendedFontVariation 只在 Type.kt 的注释里出现，无实际调用；字体文件 res/font/google_sans_flex.ttf 属于资源，留给资源那一轮处理 |
