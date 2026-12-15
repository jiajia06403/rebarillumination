# 代码审查报告（2026-12-15）

## 1. 当日提交审查

范围：`80a5262`、`12dd066`、`abfc5ae`、`db4a2b4`、`c564585`；`./gradlew build --rerun-tasks` 构建通过。
结论：**无阻塞问题**，已发布 `v1.4.1`。

| 提交 | 变更 | 结论 / 说明 |
|---|---|---|
| `80a5262` | README 中英照明说明、灯芯列表措辞 | 通过。中英文同步，表述与实现一致 |
| `12dd066` | `core-unlit-block-data` 按物品 ID 配置灯芯熄灭态 | 通过。默认 23 条映射与 `LampCore` 内置映射逐项一致，BlockData 均合法；节不存在回退内置、节存在严格按条目生效，与注释 / README 一致；键解析优先 Material ID 并兼容枚举名；EMPTY 跳过；解析异常捕获降级 |
| `abfc5ae` | 派生配方按形状分组（配方书轮播） | 通过。`group = <前缀>_derived` 仅影响配方书合并展示；原料匹配、结果按输入灯重算、旧芯返还逻辑未变；`group` 参数透传正确 |
| `db4a2b4` | 新增 `debug` 配置开关，调试日志统一门控 | 通过。`debug` lazy 缓存默认 `false`；`debugLog` 为 inline，关闭时提前 return 不构造字符串，热路径无额外分配。**已补**：README 配置表未列出 `debug`（见下） |
| `c564585` | 精简低价值调试日志 | 通过。**已修**：`LampRecipeListener` 第 68–69 行清理后留下多余空行 |

发布前顺手补齐（非阻塞）：
- `README.md` / `README.en.md` 配置表新增 `debug` 行。
- 删除 `LampRecipeListener.kt` 多余空行。

## 2. 全项目审查

范围：`src/main/kotlin` 26 个文件（约 3395 行）、资源文件、`build.gradle.kts` / `gradle.properties`；对照项目既有约定检查。

### 2.1 发现的问题

| 级别 | 位置 | 问题 | 建议 |
|---|---|---|---|
| 高 | `AbstractLampBlock.kt:487` + `FaultyLampMixin.kt:152` | **随机故障无法自然触发，且故障到期状态不一致**：`tick()` 只在 `isFaulty` 时调用 `tickFaultyMode()`；而 `tickFaultyMode()` 开头 `if (!isLit || !isFaulty) return`，随机触发分支位于其后。`fault.active` 只可能被燧石或该分支置位 → 正常灯永远不会进入随机故障，`fault-chance` / `min/max-fault-duration` 实际失效。另外随机分支只写 `endTick` 不置 `active`；到期时只把 `endTick` 归零、未 `fault.clear()`，灯仍处于 `isFaulty=true`（WAILA 显示故障中、潜行无法开关、燧石无法再触发），但 `isCurrentlyFaulty()` 为 false，外观已恢复点亮，且 `active` 落盘会跨重启保留 | `tick()` 无条件调用 `tickFaultyMode()`；内部改为：`active && isFaulting` → 到期 `fault.clear()`；`!active` → 按概率 `active=true; endTick=now+duration`；`active && endTick==0`（手动故障）直接 return。该缺陷并非今日提交引入（早于 `79fe681`），不阻塞 `v1.4.1` |
| 低 | `LampVariantButton.kt:86` | `if (player.guideHints && !player.canCraft(schema))` 恒为假：第 56 行已对 `!canCraft` 提前 return → 该 lore 提示为死分支，永不显示 | 确认预期条件（可能应为 `canCraft` 或无此分支），修正或删除 |
| 低 | `AbstractLampBlock.kt:160`、`BarLampBlock.kt:47` | `BlockFace.valueOf(...)` / `BlockFace.valueOf(...)` 对损坏 PDC 无容错，异常会阻断方块加载 | 用 `runCatching` 回退 `UP` / `NORTH` |
| 低 | `settings/decoration_lamp.yml` | 文件末尾缺换行符（不影响 YAML 解析） | 补 `\n` 即可 |
| 提示 | 全局 | 配置项为 `by lazy` 进程内缓存，修改需重启/重载（README 已注明）；`core-unlit-block-data` 节存在但删条目时该灯芯熄灭态不可见，属文档化设计；无单元测试为既定决策 | 无需改动 |

### 2.2 符合约定 / 通过项

- **架构**：单物品 + 单方块 key（每形状 1 个），颜色 / 灯芯存 PDC；旧 90 个每色 key 仍注册，旧物品经 join / 开背包 / 拾取迁移，旧方块按 key 读色并归一化到 PDC；新增形状只需改 `LampShape`。
- **命名 / 配置收敛**：所有 `NamespacedKey` 收敛于 `LampKeys` 且 `by lazy`（无 `get()` 每次新建）；配置项收敛于 `LampConfig`，带说明与 `coerceIn`。
- **配方**：108 灯具 / 85 改色 / 5 洗白 / 115 换灯芯 / 5 取芯数量与自检日志预期一致；原料用 `ItemChoice` fuzzy，不依赖组件精确比较；`PrepareItemCraftEvent` 按输入灯 PDC 重算结果；换芯 / 取芯禁 shift 批量；旧芯返还逻辑正确（无芯不返还）。
- **展示实体**：`BlockDisplay` 表达灯芯 `lit=true/false`；贴面定位偏移 = `0.5 - SURFACE_GAP - shellHalfDepth` 且沿 `-facing`，不越界；`repositionDisplayEntities` 兼容老存档。
- **周期行为**：故障 / 彩虹均挂 `tick()`，无协程 / 独立调度器残留（彩虹 bug 已随 tick 化修复）。
- **研究 / 指南**：解锁集合按注册表实际物品收集；指南变体按钮保留 PDC；配方说明页不依赖 `ItemRecipesPage` 的组件精确匹配，适配 PDC 变体。
- **文档**：README 中英文条目一致（本次补 `debug` 后完整）；`plugin.yml` 由 Gradle 生成。
- **构建**：`./gradlew build --rerun-tasks` 通过，无编译错误。

## 3. 发布记录

- 版本：`1.4.0` → `1.4.1`（`gradle.properties`）
- 提交：`2a1f7dd chore: release 1.4.1`
- 标签：`v1.4.1`（已推送 main 与 tag）
- CI：`CI-Release` run `49477319051`，`build` success + `release` success
- GitHub Release：`v1.4.1` 已发布，资产 `RebarIllumination-1.4.1.jar`（147,292 bytes）
