# 从源码编译工坊

[返回安装与联动表](../README.md)

**玩家直接下载 [Release 附件](https://github.com/keyi0714996-design/zhenrens-gun/releases/tag/v0.4.276) 即可。** 本页用于已有 NeoForge 开发环境的维护者。工程使用 `build.py` 调用 `javac`，不自动下载依赖，不包含快速制作器或本地整合包。

1. 安装 **JDK 21**、**Python 3.11+** 和 NumPy（`python -m pip install numpy`）。
2. 整理 Minecraft 1.21.1、NeoForge 21.1.248 的开发类路径，包含游戏类、NeoForge、Mixin 及相关库。加入首页列出的卓越快照、Kotlin 及源码直接引用的联动 API，例如 YACL、Bendy Lib、ParCool、Photon、LDLib2、Iris、BLOCK-HOLES 和内部载具零部件。运行时可选的模组仍可能是编译依赖，只有玩家 `mods` 文件夹不能代替开发类路径。
3. 在仓库根目录创建 `build/deps.txt`。使用 UTF-8，按类路径顺序每行写一个依赖 JAR 的实际路径，不加引号。只放一个以 `superbwarfare-0.8.10` 开头的卓越快照，勿加入工坊自身的旧 JAR。脚本自动提取卓越内置的 Simple Bedrock Model、Apricity UI 和 Curios。
4. 在仓库根目录运行：

```console
python build.py --classpath build/deps.txt --javac javac
```

如 `javac` 不是 JDK 21，请将最后一个参数改成对应编译器的完整路径。构建输出为 `dist/zhenrens-gun-1.21.1-0.4.276-neoforge.jar`。脚本会从指定卓越快照生成配套资源，其他快照的资源结构可能不同。

`build/` 与 `dist/` 留在本机。重新打包可能改变 ZIP 时间戳；比较构建内容时请按条目比较。版本页提供的 SHA-256 仅对应上传的测试成品。
