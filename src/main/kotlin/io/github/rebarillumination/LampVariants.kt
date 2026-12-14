package io.github.rebarillumination

import io.github.pylonmc.rebar.item.ItemTypeWrapper
import io.github.pylonmc.rebar.item.RebarItemSchema
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder
import io.github.pylonmc.rebar.recipe.ingredient.ItemChoice
import io.github.pylonmc.rebar.registry.RebarRegistry
import io.github.rebarillumination.util.LampColor
import io.github.rebarillumination.util.LampCore
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.persistence.PersistentDataContainerView
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import org.bukkit.Material
import org.bukkit.NamespacedKey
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
            .setModelTags(templateColor(), LampCore.CRAFT_DEFAULT)
            .name(Component.translatable(genericNameKey(shape)))
            .clearLore()
            .lore(Component.translatable(LORE_KEY))
            .build()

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

    /** 该 stack 是否为本插件的合并灯物品。 */
    fun isVariantStack(stack: ItemStack?): Boolean {
        if (stack == null) return false
        val schema = RebarItemSchema.fromStack(stack) ?: return false
        return schema.key in mergedKeys
    }

    /** 按物品 stack 反查形状（非本插件合并灯物品时返回 null）。 */
    fun shapeOf(stack: ItemStack?): LampShape? {
        val schema = stack?.let { RebarItemSchema.fromStack(it) } ?: return null
        return mergedKeyToShape[schema.key]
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
            .setModelTags(color, core)
            .name(displayName(shape, color, core))
            .clearLore()
            .lore(loreOf(core))
            .build()

    /**
     * 灯具显示名：「每色名称」，无芯时再追加「外壳」后缀（如「白色球形灯外壳」）。
     *
     * 用拼接而不是为「颜色 × 形状 × 有无灯芯」再建一套翻译键：名称本体仍由
     * `item.<形状前缀>_<颜色>.name` 提供，后缀只多一条通用键，语言文件不会膨胀。
     *
     * 物品名与 WAILA 共用本函数，保证两处叫法一致。
     */
    fun displayName(shape: LampShape, color: LampColor, core: LampCore): Component {
        val base = Component.translatable(itemNameKey(shape, color))
        return if (core.isEmpty) base.append(Component.translatable(SHELL_SUFFIX_KEY)) else base
    }

    /**
     * 构造指南页导航按钮用的图标 stack（并非 Rebar 物品，仅作展示）。
     *
     * 两种环境都能辨认：
     *  - 无资源包：直接显示 [fallback] 这个原版物品图标；各形状传入不同材质，
     *    保证没有资源包的玩家也能区分各个形状页；
     *  - 有资源包：写入与灯具一致的 custom_model_data 标记（strings[0] = 形状 key，
     *    strings[1] = 有灯芯），资源包按这些标记把该原版物品覆盖成对应形状的灯具模型。
     */
    fun guideIcon(shape: LampShape, fallback: Material): ItemStack =
        ItemStackBuilder.of(fallback)
            .set(DataComponentTypes.ITEM_MODEL, fallback.key)
            .editCustomModelData { cmd ->
                cmd.strings.add(mergedKey(shape).toString())
                cmd.strings.add(CORE_TAG_PRESENT)
            }
            .build()

    /**
     * 写入资源包用的 custom_model_data 标记（strings[0] 是 Rebar 写入的物品 key，必须保留）：
     *  - strings[1]：灯芯有无（`lamp_core=present` / `lamp_core=empty`），供资源包在 index 1 上
     *    select 切换「有灯芯 / 空壳」两种图标，不关心灯芯种类；
     *  - strings[2]：仅彩虹灯写 `lamp_color=rainbow`。彩虹灯与白灯共用同一个 ITEM_MODEL
     *    （白色染色玻璃），物品 key 又按形状合并，只能靠这个额外标记区分两者的图标。
     *
     * 这里整体替换尾部标记而非追加，保证从模板克隆出来的 stack 再次 [variantize] 时不会累积。
     */
    private fun ItemStackBuilder.setModelTags(color: LampColor, core: LampCore): ItemStackBuilder =
        editCustomModelData { cmd ->
            val tags = mutableListOf(if (core.isEmpty) CORE_TAG_EMPTY else CORE_TAG_PRESENT)
            if (color == LampColor.RAINBOW) tags.add(COLOR_TAG_RAINBOW)
            if (cmd.strings.size <= 1) {
                cmd.strings.addAll(tags)
            } else {
                cmd.strings.subList(1, cmd.strings.size).clear()
                cmd.strings.addAll(tags)
            }
        }

    /**
     * lore 组成：通用说明 + 灯芯行 + 一条随状态变化的操作提示。
     *
     * 提示行是为了让「装芯 / 取芯」这组交互可被玩家发现：无芯时讲怎么装，有芯时讲怎么取。
     */
    private fun loreOf(core: LampCore): List<Component> = listOf(
        Component.translatable(LORE_KEY),
        // 灯芯行：前缀（白色）+ 灯芯名（浅青，与前缀区分），随玩家语言渲染；无芯时为「灯芯：无」。
        Component.translatable(CORE_PREFIX_KEY)
            .append(Component.translatable(core.translationKey).color(CORE_NAME_COLOR)),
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
    private val mergedKeys: Set<NamespacedKey> by lazy {
        LampShape.entries.map { mergedKey(it) }.toSet()
    }

    /** 合并物品 key → 形状（guide 按钮反查形状用）。 */
    private val mergedKeyToShape: Map<NamespacedKey, LampShape> by lazy {
        LampShape.entries.associateBy { mergedKey(it) }
    }

    private const val LORE_KEY = "rebarillumination.item.lamp_generic.lore"
    private const val CORE_PREFIX_KEY = "rebarillumination.item.lamp_generic.core_prefix"

    /** custom_model_data strings[1] 的取值：有灯芯 / 无灯芯（须与资源包生成脚本一致）。 */
    private const val CORE_TAG_PRESENT = "lamp_core=present"
    private const val CORE_TAG_EMPTY = "lamp_core=empty"

    /** custom_model_data strings[2]：彩虹灯的额外颜色标记（与白灯共用白色染色玻璃）。 */
    private const val COLOR_TAG_RAINBOW = "lamp_color=rainbow"

    /** 无芯灯的操作提示：如何装芯。 */
    private const val CORE_EMPTY_HINT_KEY = "rebarillumination.item.lamp_generic.core_empty_hint"

    /** 有芯灯的操作提示：如何把灯芯取回。 */
    private const val CORE_REMOVE_HINT_KEY = "rebarillumination.item.lamp_generic.core_remove_hint"

    /** 无芯灯显示名后缀（「白色球形灯」+「外壳」）。 */
    private const val SHELL_SUFFIX_KEY = "rebarillumination.item.lamp_generic.shell_suffix"

    /**
     * 灯芯名的颜色：沿用 Rebar `<attr>` 的浅青 `0xa9d9e8`。
     *
     * lore 前缀「灯芯：」是默认白色，灯芯名若同为白色会连成一句；浅青是 Rebar 工具提示里
     * 表示「属性值」的既有色，既区分开也不会和黄色 `<insn>` 指令强调色混淆。
     */
    private val CORE_NAME_COLOR: TextColor = TextColor.color(0xa9d9e8)
}
