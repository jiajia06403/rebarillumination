package io.github.rebarillumination.item

import io.github.pylonmc.rebar.item.RebarItem
import org.bukkit.inventory.ItemStack

/**
 * 本插件的 Rebar 物品类型。
 *
 * 这些类都是空壳（只有 `(ItemStack)` 构造器），曾被记为「死代码」，但它们**必须存在**：
 * Rebar 的 `RebarItemSchema` 以「物品类」记录每种物品的类型
 * （`RebarItem.register(clazz, template)`），`RebarItem.fromStack` / `schema.isType` 也靠它判断类型。
 * 若 90 种灯共用一个类，就无法按类型区分物品，也无法单独给某类物品挂 Rebar 接口。
 *
 * 因此按「形状」保留 5 个类型 + 荧石粉 1 个类型；所有行为都在对应的方块类
 * （`AbstractLampBlock` 及其子类）上，物品类保持为空。
 *
 * 集中到同一文件：它们没有任何独立逻辑，拆成 6 个文件只是噪音。
 */

/** 方块灯（方块本身即染色玻璃）的物品类型。 */
class LampItem(stack: ItemStack) : RebarItem(stack)

/** 柱状灯的物品类型。 */
class PillarLampItem(stack: ItemStack) : RebarItem(stack)

/** 条状灯的物品类型。 */
class BarLampItem(stack: ItemStack) : RebarItem(stack)

/** 球形灯的物品类型。 */
class SphereLampItem(stack: ItemStack) : RebarItem(stack)

/** 贴片灯的物品类型。 */
class PatchLampItem(stack: ItemStack) : RebarItem(stack)

/** 荧石粉（illumar）的物品类型：只作为合成材料与故障解除工具，不放置方块。 */
class IllumarItem(stack: ItemStack) : RebarItem(stack)
