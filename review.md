# Rebar Illumination — 待处理问题与方案

> 状态快照：v1.4.1（2026-12-15）
> 已通过审查 / 已完成事项不记入本文件（见 git log 与 `MEMORY.md`）。
> 本文件只保留：未修复问题、待改进方案、待决策方向。

---

## 1. 待修复问题（2026-12-15 审查）

### P1（高）随机故障无法自然触发，故障到期状态不一致

- 位置：`src/main/kotlin/io/github/rebarillumination/block/AbstractLampBlock.kt:487`、
  `src/main/kotlin/io/github/rebarillumination/block/FaultyLampMixin.kt:152`
- 现象：
  - `AbstractLampBlock.tick()` 仅在 `isFaulty` 时调用 `tickFaultyMode()`；而 `tickFaultyMode()`
    开头 `if (!isLit || !isFaulty) return`，随机触发分支位于其后。`fault.active` 只可能由燧石或该分支置位
    → 正常灯永远不会进入随机故障，`fault-chance` / `min-fault-duration` / `max-fault-duration` 实际失效。
  - 随机触发分支只写 `fault.endTick`，不置 `fault.active`；到期时只把 `endTick` 归零、未 `fault.clear()`。
    灯逻辑上仍为 `isFaulty=true`（WAILA 显示故障中、潜行无法开关、燧石无法再次敲出），
    但 `isCurrentlyFaulty()` 已为 false，外观恢复点亮；且 `active` 会随 PDC 落盘跨重启保留。
- 方案：
  - `tick()` 无条件调用 `tickFaultyMode()`。
  - `tickFaultyMode()` 内改为三态：
    1. `fault.active && fault.isFaulting`：`currentTick >= endTick` 时 `fault.clear()` 并刷新展示；
    2. `!fault.active`：按 `faultChance` 掷骰，命中则 `fault.active = true` 并写入 `endTick`，刷新展示；
    3. `fault.active && endTick == 0`（燧石手动故障）：直接 return，等玩家修复。
  - 验收：`fault-chance` 调高后放置灯，观察随机进入 / 到期恢复故障，且恢复后 WAILA、潜行开关、燧石触发均正常。

### P2（低）指南按钮死分支：未研究提示 lore 永不显示

- 位置：`src/main/kotlin/io/github/rebarillumination/guide/LampVariantButton.kt:86`
- 现象：`if (player.guideHints && !player.canCraft(schema))` 恒为假——第 56 行已对 `!canCraft` 提前 return，
  该 lore 提示为死代码。
- 方案：确认预期条件（若提示用于「已可合成」或其它状态），改为对应条件；若不需要则删除该分支。

### P3（低）朝向读取缺少容错

- 位置：`src/main/kotlin/io/github/rebarillumination/block/AbstractLampBlock.kt:160`、
  `src/main/kotlin/io/github/rebarillumination/block/BarLampBlock.kt:47`
- 现象：`BlockFace.valueOf(...)` 对损坏 / 非法 PDC 字符串会抛异常，阻断方块加载。
- 方案：`runCatching { BlockFace.valueOf(it) }.getOrNull() ?: BlockFace.UP`（BarLamp 回退 `NORTH`）。

### P4（低）配置资源文件末尾缺换行符

- 位置：`src/main/resources/settings/decoration_lamp.yml`
- 方案：文件末尾补 `\n`（不影响 YAML 解析，纯格式）。

---

## 2. 待改进（架构，低优先）

- **B1：拆分 `LampShape` 的配方图案**
  - 现状：`LampShape`（`LampKeys.kt`）构造器同时带形状身份（`blockKeyPrefix` / `blockClass` /
    `itemClass` / `usesDirectStainedGlass`）与配方数据（`illumarPatterns` / `glowstonePatterns`），
    `init` 还校验图案（两表数量一致、1–3 行/列、每行等长）并绑定 `recipeKey` 的
    `top` / `center` 后缀规则。引用方仅 3 处：`RebarIlluminationRecipes.kt`（生成）、
    `LampRecipesPage.kt`（展示）、`LampKeys.recipeKey`。
  - 方案：`LampShape` 只留形状身份；新建 `LampShapeRecipes.kt`，
    `data class ShapeRecipePattern(suffix: String?, illumar: List<String>, glowstone: List<String>)`
    （校验进 `init`），用 `when (shape)` 穷举返回图案表并提供 `of(shape)` 与 `recipeKey(shape, color, index)`；
    调用点改读新对象。不改任何注册 key / 产物 / 语言 / 资源包。
  - 利：
    1. 职责单一：新增形状时身份只填 4 项，图案改动不再触碰注册身份；
    2. 配方体系演进隔离：后续机器配方 / 配方变体 / 删改某颜色配方只改配方对象，后缀规则与校验随配方模块；
    3. 编译期兜底：`when (shape)` 穷举，新增形状漏配图案直接编译失败（优于容易漏项的 Map）；
    4. 指南页与配方注册共用同一图案表，展示与实际配方不会漂移。
  - 弊 / 风险：
    1. 「新增形状只改一处」的便利变成改两处（`LampShape` + `LampShapeRecipes`）；
    2. 目前只有一套配方，拆分本身无用户可见收益，属预备重构，低优先；
    3. 搬迁 + 3 处调用点改动有回归风险：`recipeKey` 生成必须与原逻辑逐字节一致（含 `_top` / `_center`
       后缀与多图案判定），否则配方 key 和现有配方行为变化；验收靠 `build` + `runServer` 冒烟核对
       108/85/5/115/5 条数与零 ERROR；
    4. 校验若随新对象延迟初始化，异常可能推迟到首次注册才暴露——新对象初始化时应立即校验全部图案条目。

---

## 3. 待决策（产品，未动）

- **C2：更多形状（吊灯 / 霓虹灯管等）**（调光部分已删除；真实光照已删除）
  - 单形状接入成本：`LampShape` 枚举 + Block / Item 类（几何 transform）+ 配方图案
    （B1 完成后位于 `LampShapeRecipes`，否则在 `LampShape`）+ 中英语言每色名称 + 可选资源包模型 / 图标脚本。
    指南页、改色、洗白、换芯、取芯、旧数据兼容自动覆盖（均遍历 `LampShape.entries`）。
  - 候选造型：
    - 吊灯 CHANDELIER：非直用玻璃，`ItemDisplay` 外壳 + 灯芯 `BlockDisplay`，顶部悬挂；
      需评估是否超出单格（`STRUCTURE_VOID` 无碰撞）及命中盒。
    - 霓虹灯管 NEON_TUBE：细长条，水平朝向可参考 `BAR_HORIZONTAL_FACING`。
  - 配方影响：每新增 1 形状约 +60 条（单图案）/+78 条（双图案）配方，与 A2 联动；
    新增后需复测配方书 T1–T3、T6 分组展示。
  - 待定：形状清单；无资源包时是否允许回退原版材质外观；碰撞 / 命中盒要求。
