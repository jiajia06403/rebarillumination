package io.github.rebarillumination

import io.github.pylonmc.rebar.item.ItemTypeWrapper
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder
import io.github.pylonmc.rebar.recipe.ingredient.ItemChoice
import io.github.pylonmc.rebar.registry.RebarRegistry
import io.github.rebarillumination.util.LampColor
import io.github.rebarillumination.util.LampCore
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.persistence.PersistentDataContainerView
import net.kyori.adventure.text.Component
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType

/**
 * 灯具「每种形状一个 Rebar 物品」的集中实现，物品变体由两个 PDC 维度决定：
 *  - 颜色 [LampKeys.LAMP_COLOR]：决定外壳外观（ITEM_MODEL / 每色名称）。
 *  - 灯芯 [LampKeys.LAMP_CORE]：决定灯芯展示实体方块与 lore 中显示的灯芯名；
 *    合成产物默认 [LampCore.CRAFT_DEFAULT]（无灯芯），装 / 取芯只改这一个 PDC。
 *
 * 设计要点：
 *  - 每种形状的所有颜色 / 灯芯共用一个 Rebar 物品 key（[mergedKey]，如 `sphere_lamp`）与同名方块 key。
 *  - 放置时从 `BlockCreateContext.item` 读出颜色 / 灯芯写入方块 PDC；破坏掉落时据此重建变体物品。
 *  - [templateStack]（注册期）与 [variantStack]（运行期）共用 [variantize]，
 *    保证模板与运行时变体组件逐字段一致。
 *  - 旧版本按颜色分 key 的物品/方块仍保留注册（[LampMigration]），读取时迁移到本格式。
 */
object LampVariants {

    /** 所有形状均已合并为单物品；保留函数是为了让调用处语义清晰。 */
    fun isMerged(shape: LampShape): Boolean = true

    /** 合并形状的物品 / 方块 key（不带颜色后缀）。 */
    fun mergedKey(shape: LampShape) = LampKeys.mergedLampKey(shape)

    /** 从 PDC 读取颜色。 */
    fun colorFromPdc(pdc: PersistentDataContainerView): LampColor? =
        pdc.get(LampKeys.LAMP_COLOR, PersistentDataType.STRING)?.let { LampColor.fromName(it) }

    /** 从 PDC 读取灯芯；缺失/无法识别时返回 null（调用方回退默认灯芯）。 */
    fun coreFromPdc(pdc: PersistentDataContainerView): LampCore? =
        pdc.get(LampKeys.LAMP_CORE, PersistentDataType.STRING)?.let { LampCore.fromNameOrNull(it) }

    /**
     * 注册阶段构造合并物品模板（schema 尚未入 registry，不能走 [variantStack]）。
     *
     * 注意：Rebar 注册时会校验「物品名必须是 `item.<key>.name` 这个翻译键」
     * （`RebarItem.checkName`），而变体的每色名称是 `item.<shapePrefix>_<color>.name`，
     * 两者不同。故模板用**通用名称**（[genericNameKey]），每色名称只在 [variantStack] 里覆盖，
     * 这样既满足 Rebar 校验，也不影响指南 / 掉落 / 合成产物的逐色显示。
     */
    fun baseTemplate(shape: LampShape, base: ItemStack): ItemStack =
        ItemStackBuilder.copyOf(base)
            .editPdc {
                it.set(LampKeys.LAMP_COLOR, PersistentDataType.STRING, templateColor().name)
                it.set(LampKeys.LAMP_CORE, PersistentDataType.STRING, LampCore.CRAFT_DEFAULT.name)
            }
            .set(DataComponentTypes.ITEM_MODEL, templateColor().stainedGlassMaterial.key)
            .name(Component.translatable(genericNameKey(shape)))
            .clearLore()
            .lore(Component.translatable(LORE_KEY))
            .build()

    /**
     * 注册阶段构造「旧版每色一个 key」的物品模板。
     *
     * 旧 key 形如 `lamp_red`，其名称键 `item.lamp_red.name` 恰好等于 Rebar 期望的
     * `item.<key>.name`，故这里直接写真名，不会触发 Rebar 的名称校验告警。
     */
    /**
     * 注册阶段构造「旧版每色一个 key」的物品模板。
     *
     * 旧 key 形如 `lamp_red`，其名称键 `item.lamp_red.name` 恰好等于 Rebar 期望的
     * `item.<key>.name`，故这里直接写真名，不会触发 Rebar 的名称校验告警。
     *
     * 旧版本灯具的灯芯恒为海晶灯，故默认值取 [LampCore.DEFAULT]（而非新产物的 [LampCore.CRAFT_DEFAULT]），
     * 迁移出来的老物品保持原有外观。
     */
    fun templateStack(
        shape: LampShape,
        base: ItemStack,
        color: LampColor,
        core: LampCore = LampCore.DEFAULT
    ): ItemStack = variantize(base, shape, color, core)

    /**
     * 构造指定颜色 + 灯芯的变体物品 stack（指南展示、配方产物、方块掉落共用）。
     *
     * 名称沿用既有的 `item.<shapePrefix>_<color>.name` 语言键，故仍以玩家语言显示「白色球形灯」等。
     * 默认灯芯取 [LampCore.CRAFT_DEFAULT]（无灯芯），与合成产物一致。
     */
    fun variantStack(
        shape: LampShape,
        color: LampColor,
        core: LampCore = LampCore.CRAFT_DEFAULT
    ): ItemStack? {
        val schema = RebarRegistry.ITEMS[mergedKey(shape)] ?: return null
        return variantize(schema.createNewItemStack(), shape, color, core)
    }

    /** 兼容旧调用点：仅指定颜色，灯芯取默认。 */
    fun coloredStack(shape: LampShape, color: LampColor): ItemStack? = variantStack(shape, color)

    /** 该 stack 是否为本插件的合并灯物品。 */
    fun isVariantStack(stack: ItemStack?): Boolean {
        if (stack == null) return false
        val schema = io.github.pylonmc.rebar.item.RebarItemSchema.fromStack(stack) ?: return false
        return schema.key in mergedKeys
    }

    /** 读取 stack 的颜色 / 灯芯；不是合并灯时返回 null。 */
    fun variantOf(stack: ItemStack?): Pair<LampColor, LampCore>? {
        if (stack == null || !isVariantStack(stack)) return null
        val pdc = stack.persistentDataContainer
        val color = colorFromPdc(pdc) ?: return null
        return color to (coreFromPdc(pdc) ?: LampCore.DEFAULT)
    }

    /** 某形状所有灯的原料选择器（类型匹配，忽略颜色 / 灯芯组件差异）。 */
    fun anyVariantChoice(shape: LampShape): ItemChoice? {
        val schema = RebarRegistry.ITEMS[mergedKey(shape)] ?: return null
        return ItemChoice.builder().addFuzzy(ItemTypeWrapper(schema)).build()
    }

    /** 施加变体三要素：颜色 PDC + 灯芯 PDC + ITEM_MODEL 外观 + 每色名称 + 灯芯 lore 行。 */
    private fun variantize(
        base: ItemStack,
        shape: LampShape,
        color: LampColor,
        core: LampCore
    ): ItemStack =
        ItemStackBuilder.copyOf(base)
            .editPdc {
                it.set(LampKeys.LAMP_COLOR, PersistentDataType.STRING, color.name)
                it.set(LampKeys.LAMP_CORE, PersistentDataType.STRING, core.name)
            }
            .set(DataComponentTypes.ITEM_MODEL, color.stainedGlassMaterial.key)
            .name(Component.translatable(itemNameKey(shape, color)))
            .clearLore()
            .lore(loreOf(core))
            .build()

    /**
     * lore 组成：通用说明 + 灯芯行 + 一条随状态变化的操作提示。
     *
     * 提示行是为了让「装芯 / 取芯」这组交互可被玩家发现：无芯时讲怎么装，有芯时讲怎么取。
     */
    private fun loreOf(core: LampCore): List<Component> = listOf(
        Component.translatable(LORE_KEY),
        // 灯芯行：前缀 + 原版方块名（如「灯芯：海晶灯」），随玩家语言渲染；无芯时为「灯芯：无」。
        Component.translatable(CORE_PREFIX_KEY).append(Component.translatable(core.translationKey)),
        Component.translatable(if (core.isEmpty) CORE_EMPTY_HINT_KEY else CORE_REMOVE_HINT_KEY)
    )

    /** 合并物品模板所用的默认颜色（白色），仅决定未着色模板的外观。 */
    fun templateColor(): LampColor = LampColor.WHITE

    private fun itemNameKey(shape: LampShape, color: LampColor): String =
        "rebarillumination.item.${shape.blockKeyPrefix}_${color.name.lowercase()}.name"

    /** 合并物品模板的通用名称键，必须等于 Rebar 的 `item.<key>.name`（如 `item.sphere_lamp.name`）。 */
    private fun genericNameKey(shape: LampShape): String =
        "${mergedKey(shape).namespace}.item.${mergedKey(shape).key}.name"

    /** 所有合并物品的 key（用于快速判断 stack 是否为本插件灯）。 */
    private val mergedKeys: Set<org.bukkit.NamespacedKey> by lazy {
        LampShape.entries.map { mergedKey(it) }.toSet()
    }

    private const val LORE_KEY = "rebarillumination.item.lamp_generic.lore"
    private const val CORE_PREFIX_KEY = "rebarillumination.item.lamp_generic.core_prefix"

    /** 无芯灯的操作提示：如何装芯。 */
    private const val CORE_EMPTY_HINT_KEY = "rebarillumination.item.lamp_generic.core_empty_hint"

    /** 有芯灯的操作提示：如何把灯芯取回。 */
    private const val CORE_REMOVE_HINT_KEY = "rebarillumination.item.lamp_generic.core_remove_hint"
}
