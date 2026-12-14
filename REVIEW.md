# 方案可行性评估

评估日期：2026-12-14
范围：本仓库当前代码（Rebar 0.47.0-26.3 / Paper 26.3）

## 结论速览

| 方案 | 可行性 | 成本 | 主要风险 |
|---|---|---|---|
| 风弹切换灯开关 | 可行 | 小：1 个监听器 + 1 处重构 + 配置/语言各 1 条 | `STRUCTURE_VOID` 命中不可靠、无玩家时音效、故障态语义 |
| 单物品 + NBT 颜色 + 换灯芯 | 功能可行，但属于大版本重构 | 大：注册/配方/掉落/指南/研究/旧档全线改动 | 旧存档与旧物品兼容、配方结果无法动态生成 |

## 方案一：风弹切换开关状态

### 可行依据

- 现有切换只走玩家潜行右键：`src/main/kotlin/io/github/rebarillumination/block/AbstractLampBlock.kt:247-255`、`:260-267`，`toggleLight` 为 `private` 且强制要求 `Player`。
- 插件入口 `RebarIlluminationAddon.kt:31-40` 未注册任何 Bukkit 监听器，新增监听器是干净切口。
- 开关状态是 PDC 字段 `is_lit`（`LampKeys.kt:127-128`），`readState/write` 已覆盖（`AbstractLampBlock.kt:118-137`），风弹触发后沿用现有持久化路径。
- Rebar 提供 `BlockStorage.INSTANCE.get(Block)`，可从命中的 Bukkit 方块直接拿到 `RebarBlock`，判断 `is AbstractLampBlock` 即可复用逻辑。
- 原版风弹本来就会切换门/活板门/栅栏门/按钮/拉杆/钟/蜡烛的方块状态，切换灯具符合玩家直觉。

### 实现路径

1. 新增监听器，监听 `ProjectileHitEvent`，过滤 `AbstractWindCharge`（覆盖 `wind_charge` 与 `breeze_wind_charge`）。
2. `hitBlock` 为灯则切换；否则用弹射物爆点附近方块兜底（4 种形状物理方块是 `STRUCTURE_VOID`，命中箱很小）。
3. `toggleLight(player: Player)` 改为 `toggleLight(player: Player?)` 并公开：无玩家时用 `world.playSound`。
4. `onEnable` 注册监听器；`LampConfig` + `decoration_lamp.yml` 加 `wind-charge-toggle`；两种语言的 `lamp_generic.lore` 加说明。

### 风险与待定项

- `STRUCTURE_VOID` 无碰撞箱、仅有小命中箱，风弹可能穿过而命中背后的墙；必须做爆点邻域兜底，并保证一次命中只切换一次。
- 故障态是否允许风弹切换需定规则；当前潜行右键在故障态被拦截（`AbstractLampBlock.kt:234-245`）。本最小实现选择“故障态不参与风弹切换”，与玩家交互保持一致。
- 若目标 Paper 版本对风弹使用专门的爆裂事件而非 `ProjectileHitEvent`，换事件即可，核心逻辑不变。

## 方案二：单物品 + NBT 颜色 + 换“灯芯”

拆成两部分评估。

### A. 只换灯芯（保持现有 90 种注册）：容易

- 灯芯材质硬编码在两处：`AbstractLampBlock.kt:176-184` 的 `Material.SEA_LANTERN`，以及 5 个 `spawnDisplayEntities()` 中的
  `ItemStack(if (isLit) Material.SEA_LANTERN else Material.NETHERITE_BLOCK)`（如 `LampBlock.kt:43-46`）。
- 做法：新增 `LampKeys.LAMP_CORE` PDC 与 `lampCore: Material` 状态（默认 `SEA_LANTERN`），`readState/write` 带上它，
  将上述两处的亮灯材质替换为 `lampCore`；按“目标灯芯”注册若干配方。
- 注意：这只是 `ItemDisplay` 的显示材质，**不产生真实光照**（README 已说明灯具为装饰性照明），换成荧石/末地烛只是外观变化。

### B. 每种形状只注册一个物品、颜色走 NBT：可行但代价大

难点不在“往 ItemStack 里塞 NBT”，而在连带系统：

1. **注册与状态**：90 个方块/物品（`RebarIlluminationBlocks.kt:14-22`、`RebarIlluminationItems.kt:32-47`）收敛为 5 个。
   `AbstractLampBlock.init` 现在从 key 解析颜色（`AbstractLampBlock.kt:101-106`），必须改为从 `context.item` 的 PDC 读取
   （Rebar `BlockCreateContext.getItem()` 可用），`readState` 同步支持。
2. **外观**：`ITEM_MODEL` 按颜色写死（`RebarIlluminationItems.kt:39-42`）、方块灯 `block.type = color.stainedGlassMaterial`
   （`LampBlock.kt:49-51`）、语言文件 90 条 `item.<key>.name` 全部失效，需要动态 `ITEM_NAME`。
3. **掉落**：`getDropItem()` 用 `defaultItem.createNewItemStack()`（`AbstractLampBlock.kt:275-282`）拿到的是无颜色模板，
   必须改成按当前 PDC 生成，否则敲一下掉白灯。
4. **配方**：现有改色/洗白依赖“每色一个 schema + 模糊匹配”（`RebarIlluminationRecipes.kt:170-209`）。合并后需用 Rebar 的
   `ItemChoice.fuzzy(type, Map<DataComponentType, Object>)` / `exact(stack, ignored)` 做组件级匹配；且 Rebar `RebarRecipe`
   的结果是静态 `ItemStack`（无按输入动态生成结果的钩子），因此只能“每种目标色/灯芯注册一条结果固定的配方”。
5. **指南/研究**：解锁与指南页按 key 逐色添加（`RebarIlluminationResearch.kt:15-25`、`RebarIlluminationGuide.kt:23-31`），
   合并后需改为往页面塞带不同 PDC 的 ItemStack。
6. **旧档兼容是最大风险**：老世界的方块 key 是 `lamp_white` 等，删掉这些注册后 Rebar 可能加载不到灯具；背包里的老物品同理。
   要么保留旧 90 个注册作兼容别名，要么写迁移，代价都不小。

## 建议路线

1. 先做风弹切换与独立换灯芯：两者低风险、彼此独立。
2. “单物品 + NBT 颜色”作为带迁移方案的大版本重构单独排期，不与上面两项混在同一次改动中。
3. 若只想换灯芯但不合并注册，可只加灯芯 PDC 字段；代价是配方数量随颜色数膨胀（90 × 核心数），不推荐。

## 实施状态

- 风弹切换：已落地（2026-12-14），实机测试通过。
- 单物品 + NBT 颜色：已从球形灯试点推广到全部 5 种形状。每种形状只注册 1 个 Rebar 物品 /
  合并方块 key，颜色存 PDC；老存档每色方块 key 仍保留注册。指南/研究/改色/洗白/掉落均已适配。
  构建通过，`runServer` 冒烟测试 `Done`、108 条配方、零 ERROR。尚未做全形状实机回归。
