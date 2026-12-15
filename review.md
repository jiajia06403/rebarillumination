# Rebar Illumination — 待处理问题与方案

> 状态快照：v1.4.1（2026-12-15）
> 已通过审查 / 已完成事项不记入本文件（见 git log 与 `MEMORY.md`）。
> 本文件只保留：未修复问题、待改进方案、待决策方向。

---

## 1. 待改进（架构，低优先）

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

## 2. 待决策（产品，未动）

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

- **C3：自然触发故障模式（随机故障 + 限时自动恢复）**
  - 背景：原实现有 `fault-chance` / `min-fault-duration` / `max-fault-duration` 三项配置与
    `tick()` 内的掷骰分支，但分支被 `tickFaultyMode()` 开头的 `!isFaulty` 早退挡住，正常灯永远进不去；
    且命中时只写 `fault.endTick` 不置 `fault.active`，到期只清 `endTick` 不清 `active`，
    导致 WAILA / 交互仍按故障处理、外观却已恢复。P1 修复时已将随机触发与三项配置整体移出当前实现，
    仅保留「`fault.active && endTick > 0` 到期 `fault.clear()` 并刷新展示」的限时恢复逻辑；
    手动燧石故障 `endTick == 0`、不自动恢复。若重新引入自然触发，需先把以下问题定下来：
  - 触发条件：
    - 是否只对「点亮 + 已装灯芯」的灯生效？关灯 / 空芯外壳是否跳过？
    - 彩虹灯是否参与？故障期间是否暂停彩虹换色、修复后按当前 gameTime 续上？
    - 是否按维度 / 形状 / 灯芯类型 / 亮度状态限制或设白名单？创造服展示用灯是否默认豁免？
  - 概率与时长：
    - 采用「每灯每次 tick 独立掷骰」还是全局抽样（如每秒随机挑 N 盏），避免大型灯阵 TPS 抖动；
    - 是否恢复 `fault-chance`（每次检测概率）、`min-fault-duration` / `max-fault-duration`
      （单位：检测次数，实际 tick 数 = 次数 × `lamp-fault-tick-interval`），默认值与 `coerceIn` 范围；
    - `fault-chance: 0` 是否等价于完全关闭自然故障（并以此作为运维开关）。
  - 状态机与持久化：
    - 触发时必须同时写 `active = true` 与 `endTick`，到期用 `fault.clear()` 一次清空并 `updateDisplayEntities()`；
    - 手动故障（`endTick == 0`）与限时故障（`endTick > 0`）的区分已在 `FaultState.isFaulting` 保留；
    - 用世界 `gameTime` 还是绝对时间戳？区块卸载 / 服务器重启期间时间流逝，回载后是立即到期还是续期；
    - 旧存档中 `active == true && endTick == 0` 一律视为手动故障，不自动恢复。
  - 玩家交互与表现：
    - 自然故障期间的交互是否与手动故障完全一致（燧石无效、潜行禁开关、换芯拦截、空手概率修复、
      对应颜色荧石粉必修）？修复者是否需要提示「这是自然故障」？
    - 故障外观已统一按 `fault.active` 显示红石块，自然故障无需额外外观分支；
      触发瞬间是否需要粒子 / 音效反馈，还是只在进入时播放一次；
    - WAILA 是否区分手动故障与自然故障（或显示剩余时间）。
  - 验收与兼容：
    - 重新加回 3 个配置键到 `decoration_lamp.yml` / `LampConfig` / 中英 README；
    - 验收：调高 `fault-chance` 后放置点亮的灯，观察随机进入故障 → 到期后 WAILA、潜行开关、燧石再触发、
      红石块 / 灯芯外观均恢复正常；手动故障不自动恢复；重启 / 回载后状态一致。
