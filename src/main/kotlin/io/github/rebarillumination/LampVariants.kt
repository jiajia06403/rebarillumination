package io.github.rebarillumination

import io.github.pylonmc.rebar.item.builder.ItemStackBuilder
import io.github.pylonmc.rebar.recipe.ingredient.ItemChoice
import io.github.pylonmc.rebar.registry.RebarRegistry
import io.github.rebarillumination.util.LampColor
import io.papermc.paper.datacomponent.DataComponentTypes
import net.kyori.adventure.text.Component
import org.bukkit.inventory.ItemStack
import io.papermc.paper.persistence.PersistentDataContainerView
import org.bukkit.persistence.PersistentDataType

/**
 * 灯具「合并为单一物品」的试验性开关，当前仅对 [MERGED_SHAPE] 生效。
 *
 * 设计要点：
 *  - 试点形状的所有颜色共用一个 Rebar 物品 key（[mergedKey]，如 `sphere_lamp`）与同名方块 key。
 *  - 颜色存于物品 PDC 的 [LampKeys.LAMP_COLOR]，放置时由 [io.github.rebarillumination.block.AbstractLampBlock]
 *    从 `BlockCreateContext.item` 读出并写入方块 PDC；破坏掉落时再据此重建带色物品。
 *  - 每个颜色的显示 stack 由 [coloredStack] 构造：ITEM_MODEL 决定外观、ITEM_NAME 沿用既有每色语言键、
 *    PDC 决定逻辑颜色；指南与配方产物统一走这里，保证「指南仍展示全部颜色」。
 *  - [templateStack] 供注册阶段使用（此时 schema 尚未入 registry），与 [coloredStack] 共用 [colorize]，
 *    保证模板与运行时变体组件逐字段一致——改色配方靠 `addExact` 按组件精确匹配，任何差异都会失配。
 *  - 其余形状完全走旧逻辑（每色一个物品 key），因此本文件对其无副作用，便于小范围验证与回滚。
 */
object LampVariants {

    /** 试点形状：球形灯。选它是因为它用展示实体呈现颜色、不涉及 block.type 切换，风险最低。 */
    val MERGED_SHAPE: LampShape = LampShape.SPHERE

    fun isMerged(shape: LampShape): Boolean = shape == MERGED_SHAPE

    /** 合并形状的物品 / 方块 key（不带颜色后缀）。 */
    fun mergedKey(shape: LampShape) = LampKeys.mergedLampKey(shape)

    /** 从 PDC 读取颜色（方块持久化、物品变体共用同一键名）。 */
    fun colorFromPdc(pdc: PersistentDataContainerView): LampColor? =
        pdc.get(LampKeys.LAMP_COLOR, PersistentDataType.STRING)?.let { LampColor.fromName(it) }

    /**
     * 注册阶段构造合并物品模板：把颜色组件施加到基础 stack 上。
     *
     * 注册时 schema 尚未进入 registry，不能走 [coloredStack]；但二者都调用 [colorize]，
     * 故模板与运行时的同色变体组件完全一致。
     */
    fun templateStack(shape: LampShape, base: ItemStack, color: LampColor): ItemStack =
        colorize(base, shape, color)

    /**
     * 构造指定颜色的合并物品 stack（运行时：指南展示、配方产物、方块掉落共用）。
     *
     * 名称沿用既有的 `item.<shapePrefix>_<color>.name` 语言键，故指南/掉落/合成产物
     * 会以玩家语言显示「白色球形灯」等，而物品本身只占用一个 Rebar key。
     */
    fun coloredStack(shape: LampShape, color: LampColor): ItemStack? {
        val schema = RebarRegistry.ITEMS[mergedKey(shape)] ?: return null
        return colorize(schema.createNewItemStack(), shape, color)
    }

    /** 施加颜色三要素：PDC 逻辑色 + ITEM_MODEL 外观 + 每色语言名。 */
    private fun colorize(base: ItemStack, shape: LampShape, color: LampColor): ItemStack =
        ItemStackBuilder.copyOf(base)
            .editPdc { it.set(LampKeys.LAMP_COLOR, PersistentDataType.STRING, color.name) }
            .set(DataComponentTypes.ITEM_MODEL, color.stainedGlassMaterial.key)
            .name(Component.translatable(itemNameKey(shape, color)))
            .build()

    /** 构造精确匹配若干颜色的配方原料选择器（同物品 key、不同 PDC 颜色）。 */
    fun choiceForColors(shape: LampShape, colors: Collection<LampColor>): ItemChoice? {
        val builder = ItemChoice.builder()
        var added = 0
        colors.forEach { color ->
            val stack = coloredStack(shape, color) ?: return@forEach
            // 严格匹配该颜色的全部组件（ITEM_MODEL / ITEM_NAME / CUSTOM_DATA 三者共同区分颜色）。
            builder.addExact(stack)
            added++
        }
        return if (added > 0) builder.build() else null
    }

    /** 合并物品模板所用的默认颜色（白色），仅决定未着色模板的外观。 */
    fun templateColor(): LampColor = LampColor.WHITE

    private fun itemNameKey(shape: LampShape, color: LampColor): String =
        "rebarillumination.item.${shape.blockKeyPrefix}_${color.name.lowercase()}.name"
}
