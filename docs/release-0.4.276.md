# zhenren's gun · 真人的枪械工坊 0.4.276

**Minecraft 1.21.1 · NeoForge 21.1.248 · Java 21 · 卓越前线 `0.8.10-snapshot-mc1.21.1-11dcef11`**

[安装和推荐联动版本](https://github.com/keyi0714996-design/zhenrens-gun/tree/main#readme) · [按键和玩法](https://github.com/keyi0714996-design/zhenrens-gun/blob/main/docs/controls.md) · [TaCZ 枪包指南](https://github.com/keyi0714996-design/zhenrens-gun/blob/main/docs/packs.md)

**仅适用于 1.21.1 NeoForge。** 在下方 Assets 下载 `zhenrens-gun-1.21.1-0.4.276-neoforge.jar` 放入当前实例的 `mods/`。已安装同版的玩家无需重新下载。文件只改了名字，JAR 内容和 SHA-256 未变。

- 必需：上方指定的卓越快照和 Kotlin for Forge `5.12.0`。Kotlin for Forge 是依赖名称，这个版本用的是 NeoForge。
- 可选客户端：YACL `3.8.2+1.21.1-neoforge` 提供完整设置，Bendy Lib `5.1` 提供肢体弯曲。要共享跑酷体力则使用 ParCool `4.0.2.0`。
- 工坊已包含弹体，升级时先移出旧独立弹体 `junran_projectiles` 和旧工坊，避免重复加载。进入世界按 **Alt + Y** 设置。

本版重点调整持盾换弹：弹匣在握把下方先对准，再沿弹匣井方向推入。佩戴盾包背带后，趴下或使用不兼容的双手武器会自动背盾。低持和架盾都可按 **V** 盾击。

### 本版检查范围

- 隔离客户端使用主手格洛克 17、副手 SH-32：普通空仓换弹计时 68 刻，战术换弹 47 刻，均装满 17 发。计时不含收盾和复位。
- 无护甲目标分别受到低持和架盾盾击各 10 点伤害，记录到击退。检查了趴下、双手枪站立、切回兼容手枪、再次趴下和起身时的盾位。
- 发布源码全量编译后，JAR 内 1,532 个条目与测试成品逐项内容相同，其中 946 个为 class 文件。该检查不代表所有枪械、镜像握持和视角均已实机验收。

### 下载校验

附件大小：38,411,314 字节。SHA-256：

```text
5b38087b7b574f446737a2d635f170725d6f5e6c674bf41bf048cd8f353722b0
```
