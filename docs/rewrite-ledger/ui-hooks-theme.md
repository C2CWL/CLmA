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
