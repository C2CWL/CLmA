# CLmA plugin discovery

CLmA discovers plugins from GitHub repositories tagged `clma-plugin`.

Only release assets ending in `.apk` become directly installable. Each APK asset is listed as a separate entry and passes through `PluginRepository.install`, which validates `clma-plugin.json`, id, version, entry class and host compatibility before installation.

Repositories without a native APK remain source-discovery entries. CLmA does not download or execute external source code from them.

The canonical plugin collection is [C2CWL/CLmA-native-plugins](https://github.com/C2CWL/CLmA-native-plugins).
