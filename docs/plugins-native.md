# CLmA 原生 Android 插件（第一版）

## 目标

在 CLmA 内引入一套原生 Android 插件机制，对标 dsh-go 插件的关键体验：

- 插件以独立 APK 分发，包含清单、Kotlin/Java 实现和可选设置界面。
- 宿主读取 APK 内的 `assets/clma-plugin.json`，校验后加载到宿主进程。
- 插件可注册聊天工具，并可提供原生 Android `View` 作为设置界面。
- 设置中心提供统一的插件入口，支持安装、启用、禁用、卸载。

第一版不包含插件市场、签名链、远程分发或独立进程隔离。

## 插件结构

```text
sample-plugin/
├── src/main/assets/clma-plugin.json
└── src/main/java/.../HelloPlugin.kt
```

清单示例：

```json
{
  "id": "com.example.hello",
  "name": "Hello Plugin",
  "version": "1.0.0",
  "description": "示例插件",
  "minHostVersion": "5.0.0",
  "entry": "com.example.plugin.HelloPlugin"
}
```

工具不是写在清单里的，而是在实现类里通过 `tools()` 返回 `PluginTool`；
可选的设置界面通过 `settingsSurface()` 返回 `PluginSettingsSurface`。

实现类必须实现 `com.clma.plugin.api.ClmaPlugin`：

```kotlin
class HelloPlugin : ClmaPlugin {
    override val descriptor = PluginDescriptor(
        id = "com.example.hello",
        name = "Hello Plugin",
        version = "1.0.0",
    )

    override fun tools(): List<PluginTool> = listOf(helloTool)

    override fun settingsSurface(): PluginSettingsSurface? = null
}
```

`PluginTool.execute(inputJson)` 接收 JSON 对象字符串并返回纯文本结果；完整接口见 `plugin-api/src/main/java/com/clma/plugin/api/ClmaPlugin.kt`。

## 加载流程

1. 用户在设置中选择 APK，系统复制到应用私有目录 `noBackupFilesDir/native-plugins/<id>-<version>-<size>.apk`。目标文件会先设为只读再写入内容，避免 Android 14+ 拒绝加载可写的 dex 文件；旧版本安装的可写 APK 在下次启动时会自动重写为只读。
2. 宿主读取 `assets/clma-plugin.json`，校验 id、版本、入口类名与宿主版本。
3. 使用 `DexClassLoader` 加载入口类，父加载器为宿主 `context.classLoader`，保证 `ClmaPlugin` API 类型一致。
4. 插件实例注册到 `PluginRepository`，聊天工具通过 `ChatToolFactory` 暴露给模型。
5. 状态持久化在 `noBackupFilesDir/native-plugins/registry.json`（原子替换写入），启用/禁用不会删除 APK。同 id 的新版本会清理旧 APK 和旧的 dex 缓存。

## 安全边界

- 插件代码在宿主进程中运行，拥有宿主权限；只应安装可信来源的插件。
- 清单 id、版本和入口类名做白名单字符校验，避免路径穿越；注册表里的 APK 路径必须位于插件目录内，且其规范路径不能以目录前缀冒充（如 `native-plugins-evil`）。
- 交给 `DexClassLoader` 的 APK 必须没有写权限；创建时先设为只读再写入，加载前再次检查并修复旧文件。
- 宿主版本比较只解析数字主版本，避免预发布后缀导致误判。
- 当前未做 APK 签名校验、权限沙箱或独立进程隔离；这些属于后续版本。

## 已知限制

- 不兼容 dsh-go 的 Node/TypeScript 插件包，需按本 API 重新打包。
- 设置界面仅支持原生 `View`，不支持 Compose 直接作为插件边界。
- 插件升级采用同 id 覆盖安装，不保留旧版本回滚包。
- 原生插件是个人维护的附带能力，不做长期兼容性承诺；宿主会尽量保持 API 与加载路径兼容并修复明确 bug，但插件在特定设备或版本上无法使用时不一定能提供适配。
- CI 负责编译验证；本 PR 未在本地执行构建。

## Plugin sources and adapters

Settings center → Plugins includes source discovery backed by adapters:

- `DshGoMarketSourceAdapter`: public DSH Go Marketplace API V2.
- `GitHubTopicMarketSourceAdapter`: GitHub repositories using the `clma-plugin` topic.
- More ecosystems can be added as source adapters without changing the UI.

Source adapters normalize external metadata into `PluginMarketEntry`. Package adapters then decide what the host can do with each entry:

- native APK → direct install through the existing plugin loader; GitHub release APK assets get a one-click download/install action;
- DSH Go package → external CLI command only;
- GitHub repository → source discovery and manual adaptation;
- unknown package → manual build required.

This conversion layer is intentionally separate from discovery. JS/TS-to-APK conversion needs its own runtime adapter, permission bridge, build pipeline, and security review.

## Known limitations

- Marketplace discovery itself is read-only and never auto-installs anything; one-click download/install requires explicit confirmation and is available only for native APK release entries.
- DSH Package Protocol V2 artifacts and GitHub source repositories are not CLmA native APK plugins.
- CI compiles and verifies changes; this PR was not built locally.
