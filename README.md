# zhenren's gun · 真人的枪械工坊

**卓越前线（Superb Warfare）附属模组。先按 Minecraft 版本和加载器选下载。**

| 游戏版本 | 工坊与下载 | 对应的卓越 | 环境与联动 |
| --- | --- | --- | --- |
| 1.20.1 Forge | [0.4.284-forge.1 预发布](https://github.com/keyi0714996-design/zhenrens-gun/releases/tag/v0.4.284-forge.1) | `0.9.0-mc1.20.1-b66d4f6`，不支持 `0.8.9.2` | Java 17 · Forge 47.4.22 · [前置、联动与测试范围](forge-1.20.1/README.md) |
| 1.21.1 NeoForge | [0.4.283 预发布](https://github.com/keyi0714996-design/zhenrens-gun/releases/tag/v0.4.283) | `0.8.10-snapshot-mc1.21.1-11dcef11` | Java 21 · NeoForge 21.1.248 · 见下方安装表 |

**工坊源码**：[Forge 1.20.1](forge-1.20.1/src/main) · [NeoForge 1.21.1](src/main) · [下载两版完整源码 ZIP](https://github.com/keyi0714996-design/zhenrens-gun/archive/refs/heads/main.zip)

[操作指南](docs/controls.md) · [枪包安装与支持版本](docs/packs.md) · [NeoForge 编译](docs/build.md) · [Forge 编译](forge-1.20.1/README.md#从源码构建)

两份 JAR 不能混用。旧版文件名中的 `junran` 已更改；物品、资源、存档引用的内部 ID 保持不变。更换加载器时请用独立实例。

工坊给卓越的枪械加入实体弹匣、战术换弹、指向性射击和不同武器的持枪动作。你可以带盾换弹、卧倒后侧翻射击、用滚轮调节复合弓拉力，也可以把已有的 TaCZ 枪包交给卓越加载。

只玩卓越原生枪械可以跳过枪包导入。**1.20.1 玩家请直接看 [Forge 安装说明](forge-1.20.1/README.md)**，以下依赖和联动表仅适用于 1.21.1。

## 两版更新

两版都调整了近墙连射和换弹时的圆圈准星。Forge 版还修正了准星投影方向与滑铲后头、手和枪偏离身体的问题。[1.20.1 验证范围](forge-1.20.1/README.md) · [1.21.1 验证范围](docs/release-0.4.283.md)。1.21.1 测试实例中另有跑酷动作无法触发的反馈，仍待复测。

## 局部破坏与弹道记录

进入世界按 **Alt + Y → 局部破坏**。房主或管理员可开启方块局部破坏，默认关闭。普通动能弹可以在支持的完整方块上留下孔洞，贯穿时损失速度与伤害；掠过石材和金属时还可能跳弹。破损面默认不再叠加卓越弹孔。

本体与实验武器按注册名预设，未适配枪包按单弹估算。房主可分别设置穿透性、破坏值和有效射程。破坏值只控制孔的半径。穿出目标消耗穿透性。「硬表面跳弹」和「普通动能弹穿过生物」可分别开关。见[逐枪初值与弹种覆盖](docs/impact-profiles.md)。

在 **弹道与破坏规则 → 弹道记录器** 中可单独开启记录，查看自己的弹道、碰撞和跳弹位置。仅查看弹道无需开启方块破坏。详见[设置与试射](docs/controls.md#局部破坏和弹道记录)。

## 1.21.1 NeoForge 安装

1. 在启动器中新建或选择 **Minecraft 1.21.1 / NeoForge 21.1.248 / Java 21** 实例。开启版本隔离时，请打开这个版本自己的游戏目录。
2. 把下表中的三个 JAR 放进该目录的 `mods/`，每个模组只留一个版本。联机时，服务器和客户端使用相同的工坊、卓越和玩法模组版本。
3. 进入世界后按 **Alt + Y** 打开「枪械工坊设置」。安装 YACL 后可查看完整设置，进入「模组联动」检查已识别的版本。未安装或版本不匹配的联动无法展开。

| 必装 | 本版测试使用 | 安装说明 |
| --- | --- | --- |
| 真人的枪械工坊 | `zhenrens-gun-1.21.1-0.4.283-neoforge.jar` | 下载版本页 **Assets** 中的 `.jar`，不要把 GitHub 的 Source code 压缩包放进 `mods`。 |
| [卓越前线 / Superb Warfare](https://www.curseforge.com/minecraft/mc-mods/superb-warfare) | `0.8.10-snapshot-mc1.21.1-11dcef11` | **需要 0.8.10 快照**。链接是项目页，请核对文件名。`0.8.9.x` 不满足工坊声明的 `[0.8.10-snapshot,0.9)`，其他快照也可能改变动画或接口。 |
| [Kotlin for Forge](https://www.curseforge.com/minecraft/mc-mods/kotlin-for-forge/files/8335665) | `5.12.0` | 卓越使用的 Kotlin 加载器，文件名 `kotlinforforge-5.12.0-all.jar`。 |

> 升级旧实例时，移走旧工坊和独立弹体模组 `junran_projectiles`，弹体已经并入工坊。实验装备也已内置，无需旧实验包 `junran_hd2`。更新前备份存档和配置。

## 1.21.1 NeoForge 联动怎么选

下表列出 **1.21.1 的参考版本**。标有“客户端”的只需在玩家端安装。范围表示代码或加载器的检查条件，不代表其中每个版本都经过实机验证。

| 推荐程度 | 联动与版本 | 装在哪里、有什么用 |
| --- | --- | --- |
| 推荐 | [YetAnotherConfigLib / YACL](https://modrinth.com/mod/yacl/version/7TVdVtxF) `3.8.2+1.21.1-neoforge` | 客户端。提供完整的 **Alt + Y** 图形设置、逐枪调整与联动页。未装时只有简化设置。 |
| 推荐 | [Bendy Lib](https://github.com/KosmX/bendy-lib) `5.1` | 客户端。让第三人称肘部随握点弯曲。测试文件是 `bendy-lib-forge-5.1.jar`，工坊接受 `5.1 ≤ 版本 < 6`。 |
| 推荐体力玩法 | [ParCool!](https://www.curseforge.com/minecraft/mc-mods/parcool/files/9415760) `4.0.2.0` | 客户端和服务端。快跑、攀爬、滑铲、翻滚与武器占手联动；负重、开火和屏息共用体力。工坊识别 `4.x`，本表这版要求 NeoForge 至少 `21.1.248`。 |
| 可选火焰特效 | [Photon 2](https://github.com/Low-Drag-MC/Photon) `2.2.9` + [LDLib2](https://github.com/Low-Drag-MC/LDLib2) `2.2.43` | 客户端特效。用于焚燃者的喷流和粒子碰撞。两者配套安装；此版 Photon 已带 Kilagraph `21.1.0.15`。 |
| 可选光影 | Iris `1.8.14-beta.1+mc1.21.1` | 客户端。焚燃者区分光影和阴影渲染阶段。仅记录测试组合，具体观感取决于光影包。 |

### 已经随卓越提供

使用上面的卓越快照时，**无需重复安装** Curios `9.2.0+1.21.1`（盾包背带、牛仔枪套和背包供弹）、Simple Bedrock Model `2.6.0`（骨骼模型）、Apricity UI `1.3.0`（弹药界面）。该快照还内置 Cloth Config `15.0.140` 和 GeckoLib `4.7.5`。

### 仅特定整合包或作者需要

- **枪包快速制作器 `1.0.1`**：用于制作和编辑内容的独立附属，需要工坊和 YACL。本次下载只包含工坊；导入现成 TaCZ 包无需制作器。
- **菌染载具零部件**：内部载具与矛枪、维修枪联动。测试文件版本 `0.8.359-road-joint8-fleet1`，模组元数据为 `0.8.265`。普通玩家无需安装。

## 第一次进游戏可以试什么

| 目标 | 怎么操作 |
| --- | --- |
| 看枪实际指向哪里 | **Alt + Y** 中启用指向性射击和双准星。转动视角：固定十字是屏幕中心，圆圈是散布前的发射方向。自由瞄准模式下，停手保留偏移，按住瞄准才回中。 |
| 体验实体弹匣 | 开启实体弹匣，一手拿匹配的散装弹药、一手拿弹匣，按住右键逐发压入。打开背包，鼠标拿起弹匣右键点枪。短按 **R** 普通换弹，长按 **R** 战术换弹。 |
| 试持盾换弹 | 创造模式取格洛克 17 和 SH-32，主手枪、副手盾。按 **V** 盾击，按 **R** 换弹。把「盾包背带」装进 Curios 背部槽，再按 **X** 趴下查看背盾。 |
| 试战术动作 | **X** 趴下，按住 **Shift + A / D** 连续翻身，松开即停。移动时按 **左 Alt** 飞扑，按疾跑键快速起身。左右探头需在按键设置中自行绑定。 |
| 扔雷或下手抛 | 普通手雷左键扔、右键从下往上抛。按住蓄力、滚轮微调，松开投出。持盾和雷时按 **R** 在举盾和投雷之间切换。 |
| 导入 TaCZ 枪包 | 在 `mods` **旁边**建 `sbw tacz/`，放入原包并重启。到 **Alt + Y → TaCZ × 卓越** 查看识别状态。详见[八组已记录版本及限制](docs/packs.md)。 |

S-11 矛枪、SH-32 盾、焚燃者和 MGX-42 子弹风暴是**内置实验装备**，没有生存合成配方。先在创造模式搜索名称取用。

## 遇到问题

- **启动报依赖错误**：优先核对卓越文件名末尾的 `11dcef11`、Kotlin 加载器和 NeoForge 版本，并检查是否残留旧独立弹体。
- **能进游戏但选项少、联动灰色**：确认 YACL 是 NeoForge 版；检查对应联动是否安装、版本是否匹配。世界规则与服务器权限可能限制本机修改。
- **枪包里有枪但没有特效或动作**：先补齐被引用的本体资源，再检查[枪包识别、原动作和外部前置](docs/packs.md)。模型能显示不代表作者脚本已运行。
- **按键不生效**：检查「选项 → 控制 → 按键绑定」的冲突和实际绑定。更多细节见[完整操作指南](docs/controls.md)。

## 版本与素材

[本版实测范围及 SHA-256](docs/release-0.4.283.md) · [模组元数据](src/main/resources/META-INF/neoforge.mods.toml) · [实验装备](src/main/resources/META-INF/experimental-credits.txt) · [TaCZ 默认特效](src/main/resources/dev/junran/gunworkshop/stockfx/NOTICE.txt) · [TaCZ 默认动作](src/main/resources/dev/junran/gunworkshop/tacz-defaults/NOTICE.txt)

本仓库公开工坊源码与测试版本。公开可读不改变源码和素材原有的授权条件。第三方模型、声音及其他素材保留各自的权利和来源说明。下载中不附带卓越本体、其他联动模组或社区枪包。
