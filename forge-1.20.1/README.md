# zhenren's gun · 真人的枪械工坊 | 1.20.1 Forge

[下载 0.4.284-forge.1](https://github.com/keyi0714996-design/zhenrens-gun/releases/tag/v0.4.284-forge.1) · [1.21.1 NeoForge 版](../README.md) · [操作指南](../docs/controls.md)

工坊是卓越前线的附属，在原有枪械上增加弹匣管理、战术换弹、持枪与战术动作、指向性射击和 TaCZ 枪包导入。这是 **Forge 移植预发布**，请用独立的 **Minecraft 1.20.1、Forge 47.4.22、Java 17** 实例试用。

## 安装

把以下四个文件放进同一个实例的 `mods/`。工坊在下载页 **Assets** 里，第三方前置需另备。不要同时放入 1.21.1 工坊或旧独立弹体模组。

| 必装 | 核对文件名 |
| --- | --- |
| 真人的枪械工坊 | `zhenrens-gun-1.20.1-0.4.284-forge.1.jar` |
| 卓越前线 | `superbwarfare-0.9.0-mc1.20.1-b66d4f6.jar` |
| Kotlin for Forge | `kotlinforforge-4.12.0-all.jar` |
| Spark Core | `spark_core-1.20.1-1.4.8-substep-stamp-articulation.jar` |

**先确认卓越文件名末尾是 `b66d4f6`。** 版本声明只检查 `0.9.0`，同版本其他构建不一定具备相同的接口。`0.8.9.2-65d985a64` 缺少工坊直接引用的 36 个类，包括 `GeoGunRenderer`、`GunRenderContext` 和 `AttachmentDefinition`，不能靠更改版本号解决。

## 推荐联动

| 可选 | 这次启动使用的版本 | 用处 |
| --- | --- | --- |
| YACL（客户端） | `yet_another_config_lib_v3-3.6.6+1.20.1-forge.jar` | 完整的 Alt + Y 设置、逐枪配置及联动页。未安装时走简化入口。 |
| Bendy Lib（客户端） | `bendy-lib-forge-4.0.0.jar` | 第三人称肘膝弯曲。 |
| ParCool! | `ParCool-1.20.1-3.4.3.3.jar` | 识别 `3.4.3.x` 的快跑、滑铲、攀爬状态及共享体力。不要装 NeoForge 的 4.x 版。 |

这份卓越自带 Curios 5.14.1、Simple Bedrock Model 2.6.0、Apricity UI 1.3.0、GeckoLib 4.4.6。工坊已嵌入 MixinExtras 0.5.0。这些都不必单独装。

## 第一次试用

1. 进世界按 **Alt + Y**。先试指向性射击，固定十字代表屏幕中心，圆圈表示散布前的发射方向。
2. 开启实体弹匣，一手拿匹配的弹匣、一手拿散装弹药，按住右键压弹。背包里拿起弹匣右键点枪。短按 **R** 普通换弹，长按 **R** 战术换弹。
3. 创造模式取一把格洛克和 SH-32 盾牌，副手持盾，试 **V** 盾击和持盾换弹。戴上盾包背带后按 **X** 趴下，检查背盾位置。**Shift + A / D** 侧翻，松开停止。S-11、SH-32、焚燃者和子弹风暴是实验装备，无合成配方。
4. 导入枪包时，将原包放在与 `mods/` 同级的 **`sbw tacz/`**，重启后进入 **Alt + Y → TaCZ × 卓越** 查看识别结果。生成内容在 `.sbw-tacz-cache/`，原包无需修改。外部模组脚本与特殊效果不保证复现。[枪包记录](../docs/packs.md)用于参考，不能当作 Forge 逐枪实测结果。

## 0.4.284-forge.1 改动与实测

连续滑铲后，上一帧的头部位移不再叠加。滑铲时按当前动作判断持枪手，用身体的实际旋转修正握点。复测时在创造平地拿 Vector，前进快跑中短按或长按 ParCool 的爬行键，松开后等站稳，按 F5 切正面和背面，重复数次。

隔离单人世界安装了上面四个必装文件和三个推荐联动。Vector 三轮第三人称起身后的头部位置和侧倾均回到原位，70 个滑铲采样帧均识别到主手。另检查了第一人称滑铲与起身。未覆盖全枪种、攀爬、专用服务器及联机。1.20.1 使用 ParCool 3.4.3.x，不包含 4.x 专属接口和 Photon 2 联动。

本次发布也包含 Forge 的准星方向修正，以及减少近墙连射、换弹时圆圈突然回中的改动。进世界按 **Alt + Y → 局部破坏** 可以打开方块破坏（默认关闭），配置贯穿、跳弹和弹道记录。破坏值只调整孔的半径。[逐枪参数与试射方法](../docs/impact-profiles.md)。

## 从源码构建

在本目录使用 JDK 17、Gradle 8.8、Python 3。把上面列出的卓越、Kotlin、Spark Core、ParCool、YACL、`bendy-lib-forge-4.0.0.jar` 和 `mixinextras-forge-0.5.0.jar` 放入空的 `libs/`。编译时也需要可选联动的 API。

```shell
python prepare_libs.py
gradle build
```

脚本校验卓越 SHA-256 并提取编译所需的嵌套依赖。ForgeGradle 6.0.54 执行 `reobfJar` 后，取 `build/libs/` 下的工坊 JAR。`libs/` 只给编译器使用，切勿整目录复制到游戏。源码使用已提交的 `zhenrens-gun.refmap.json`；改动 Mixin 目标时需同步更新并在生产映射下验证。
