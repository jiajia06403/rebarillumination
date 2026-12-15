package io.github.rebarillumination

import io.github.pylonmc.rebar.item.RebarItem
import io.github.rebarillumination.block.AbstractLampBlock
import io.github.rebarillumination.block.BarLampBlock
import io.github.rebarillumination.block.LampBlock
import io.github.rebarillumination.block.PatchLampBlock
import io.github.rebarillumination.block.PillarLampBlock
import io.github.rebarillumination.block.SphereLampBlock
import io.github.rebarillumination.item.BarLampItem
import io.github.rebarillumination.item.LampItem
import io.github.rebarillumination.item.PatchLampItem
import io.github.rebarillumination.item.PillarLampItem
import io.github.rebarillumination.item.SphereLampItem
import io.github.rebarillumination.util.LampColor
import io.github.rebarillumination.util.LampCore
import kotlin.reflect.KClass
import org.bukkit.Material
import org.bukkit.NamespacedKey

/**
 * 灯具形状的集中登记处。
 *
 * 重构前，形如 `"lamp_"` / `"pillar_lamp_"` / `"bar_lamp_"` / `"sphere_lamp_"` /
 * `"patch_lamp_"` / `"illumar_"` 的 key 前缀被硬编码在 Blocks / Items / Recipes /
 * Research / Guide / FaultyLampMixin 等至少 6 个文件中。一旦新增形状或改名，极易漏改，
 * 是典型的“隐性耦合”隐患。这里把形状与对应的方块/物品类、key 前缀统一登记，
 * 新增形状只需在此处添加一项。
 */
enum class LampShape(
    /** 方块 / 物品注册 key 的前缀，例如 `"lamp"` 对应 `"lamp_white"`。 */
    val blockKeyPrefix: String,
    val blockClass: KClass<out AbstractLampBlock>,
    val itemClass: KClass<out RebarItem>,
    /**
     * true 表示方块本身即染色玻璃（LampBlock），无需贴片展示实体，物品也直接使用该材质；
     * false 表示方块为 STRUCTURE_VOID（不可见），需依靠 shell 展示实体并借助 ITEM_MODEL 显示外观。
     */
    val usesDirectStainedGlass: Boolean,
    /**
     * 有荧石粉时的合成图案。`I` 为对应颜色的荧石粉，`N` 为任意金属粒，空格为留空。
     * 多个图案表示该形状有多条配方（贴片灯上/下两种贴法，按 `_top` / `_center` 后缀区分）。
     */
    val illumarPatterns: List<List<String>>,
    /** 无色灯的合成图案（以萤石粉 `G` 取代荧石粉）。元素个数与 [illumarPatterns] 必须一致。 */
    val glowstonePatterns: List<List<String>>
) {
    LAMP(
        "lamp", LampBlock::class, LampItem::class, true,
        illumarPatterns = listOf(listOf("NNN", "NIN", "NNN")),
        glowstonePatterns = listOf(listOf("NNN", "NGN", "NNN"))
    ),
    PILLAR(
        "pillar_lamp", PillarLampBlock::class, PillarLampItem::class, false,
        illumarPatterns = listOf(listOf(" N ", " I ", " N ")),
        glowstonePatterns = listOf(listOf(" N ", " G ", " N "))
    ),
    BAR(
        "bar_lamp", BarLampBlock::class, BarLampItem::class, false,
        illumarPatterns = listOf(listOf("NIN")),
        glowstonePatterns = listOf(listOf("NGN"))
    ),
    SPHERE(
        "sphere_lamp", SphereLampBlock::class, SphereLampItem::class, false,
        illumarPatterns = listOf(listOf(" N ", "NIN", " N ")),
        glowstonePatterns = listOf(listOf(" N ", "NGN", " N "))
    ),
    PATCH(
        "patch_lamp", PatchLampBlock::class, PatchLampItem::class, false,
        illumarPatterns = listOf(listOf("NNN", " I "), listOf(" I ", "NNN")),
        glowstonePatterns = listOf(listOf("NNN", " G "), listOf(" G ", "NNN"))
    );

    init {
        require(illumarPatterns.size == glowstonePatterns.size) {
            "$blockKeyPrefix: illumarPatterns 与 glowstonePatterns 数量必须一致"
        }
        (illumarPatterns + glowstonePatterns).forEach { pattern ->
            require(pattern.isNotEmpty() && pattern.size <= 3 && pattern.all { it.length in 1..3 }) {
                "$blockKeyPrefix: 图案必须是 1–3 行、每行 1–3 列，实际为 $pattern"
            }
            require(pattern.map { it.length }.distinct().size == 1) {
                "$blockKeyPrefix: 图案每行长度必须相同，实际为 $pattern"
            }
        }
    }

    /** 旧版「每色一个 key」的方块 / 物品注册 key（仅用于旧存档兼容与迁移，新内容统一用 [mergedLampKey]）。 */
    fun blockKey(color: LampColor): NamespacedKey =
        NamespacedKey(RebarIlluminationAddon.instance, "${blockKeyPrefix}_${color.name.lowercase()}")

    /** 该形状第 [index] 条配方的注册 key（单配方形状直接复用 [blockKey]，多配方附加 `_top` / `_center`）。 */
    fun recipeKey(color: LampColor, index: Int): NamespacedKey =
        if (illumarPatterns.size == 1) blockKey(color)
        else NamespacedKey(
            RebarIlluminationAddon.instance,
            "${blockKeyPrefix}_${color.name.lowercase()}_${RECIPE_SUFFIXES[index]}"
        )

    companion object {
        private val RECIPE_SUFFIXES = listOf("top", "center")
    }
}

/**
 * 与命名相关的统一来源：物品 key、配方 key、以及方块持久化数据（PDC）键。
 *
 * PDC 键此前散落在 [AbstractLampBlock]、[BarLampBlock]、[FaultyLamp] 三处，
 * 且部分写成 `val XXX get() = NamespacedKey(...)`，**每次读取都会新建对象**。
 * 现全部收敛到这里，统一用 `by lazy` 只构造一次
 * （用 lazy 而非直接初始化，避免类初始化早于 `onEnable` 时访问未赋值的 instance）。
 */
object LampKeys {
    const val ILLUMAR_PREFIX = "illumar"

    // ---- 注册 key ----

    /** 某颜色荧石粉物品对应的注册 key。 */
    fun illumarKey(color: LampColor): NamespacedKey = key("${ILLUMAR_PREFIX}_${color.name.lowercase()}")

    /** 荧石粉物品 key 名（不含命名空间）→ 颜色，用于交互时反查颜色（O(1) 取代逐色遍历）。 */
    val illumarColorByKeyName: Map<String, LampColor> by lazy {
        LampColor.entries.associateBy { illumarKey(it).key }
    }

    // ---- 方块 PDC 键 ----

    /** 灯是否点亮。 */
    val IS_LIT: NamespacedKey by lazy { key("is_lit") }

    /** 灯的朝向（竖直方向）。 */
    val FACING: NamespacedKey by lazy { key("facing") }

    /**
     * 灯具放置时的水平朝向（仅 NORTH / EAST / SOUTH / WEST）。
     *
     * 竖直朝向（[FACING] 为 UP / DOWN）时，[FACING] 无法区分绕竖直轴的朝向，
     * 灯芯（尤其方块灯、条状灯）改用本键决定正面朝向。
     * 旧存档只有条状灯写过本键（旧代码名 `BAR_HORIZONTAL_FACING`，键名不变）。
     */
    val HORIZONTAL_FACING: NamespacedKey by lazy { key("lamp_facing") }

    /** 灯是否处于（手动触发的）故障模式。 */
    val IS_FAULTY: NamespacedKey by lazy { key("is_faulty") }

    /** 当前故障的结束时刻（世界 gameTime）。 */
    val FAULTY_END_TICK: NamespacedKey by lazy { key("faulty_tick") }

    /**
     * 合并物品变体的颜色，存于【物品】PDC（字符串，取 [LampColor.name]）。
     *
     * 每种形状的所有颜色共用一个物品 key，颜色由本键决定；方块侧复用同名键持久化。
     */
    val LAMP_COLOR: NamespacedKey by lazy { key("lamp_color") }

    /**
     * 灯具「灯芯」类型，存于【物品 / 方块】PDC（字符串，取 [io.github.rebarillumination.util.LampCore.name]）。
     *
     * 与 [LAMP_COLOR] 同款机制：同一形状共用一个物品 key，灯芯只改变展示实体方块与 lore。
     */
    val LAMP_CORE: NamespacedKey by lazy { key("lamp_core") }

    /** 插件配置根节 `config.yml` 中的键。 */
    val CONFIG_KEY: NamespacedKey by lazy { key("decoration_lamp") }

    /**
     * 合并后的物品 / 方块 key（不带颜色后缀），例如球形灯为 `sphere_lamp`。
     * 老存档中每色独立的方块 key（如 `sphere_lamp_red`）依旧注册，互不冲突。
     */
    fun mergedLampKey(shape: LampShape): NamespacedKey = key(shape.blockKeyPrefix)

    // ---- 指南页 / 研究 key ----

    /**
     * 顶层 `illumination`：指南根页与研究节点共用同名 key。
     * 两者分属 Guide / Research 两个注册表，同名不会冲突。
     */
    val ROOT: NamespacedKey by lazy { key("illumination") }

    /** 荧石粉指南页。 */
    val ILLUMAR_GUIDE_PAGE: NamespacedKey by lazy { key("illumination_illumar") }

    /** 某形状的指南页 key（`illumination_<前缀>s`，如 `illumination_pillar_lamps`）。仅在初始化时调用。 */
    fun guidePageKey(shape: LampShape): NamespacedKey = key("illumination_${shape.blockKeyPrefix}s")

    /**
     * 灯具配方说明页 key（所有形状共用，标题里再拼形状名）。
     *
     * 不使用 Rebar 的 `ItemRecipesPage`：它按 `isOutput` 的 `isSimilar` 精确匹配组件，
     * 而本插件配方的产物颜色 / 灯芯由 PDC 决定、占位结果只是白色，导致配方页展示错乱。
     */
    val LAMP_RECIPES_GUIDE_PAGE: NamespacedKey by lazy { key("lamp_recipes") }

    // ---- 配方 key ----

    /** 改色配方 key：每形状 × 每目标色一条。 */
    fun recolorRecipeKey(shape: LampShape, target: LampColor): NamespacedKey =
        key("recolor_${shape.blockKeyPrefix}_${target.name.lowercase()}")

    /** 洗白配方 key：每形状一条。 */
    fun washRecipeKey(shape: LampShape): NamespacedKey = key("wash_${shape.blockKeyPrefix}")

    /** 换灯芯配方 key：每形状 × 每目标灯芯一条。 */
    fun recoreRecipeKey(shape: LampShape, core: LampCore): NamespacedKey =
        key("recore_${shape.blockKeyPrefix}_${core.name.lowercase()}")

    /**
     * 取回灯芯配方 key：每形状一条。
     *
     * 单原料（灯）→ 同色无芯灯，旧灯芯合成后由监听器返还；`uncore_` 前缀刻意与 `recore_` 区分，
     * 两者在 [io.github.rebarillumination.LampRecipeListener] 里共用同一套「换芯类配方」处理。
     */
    fun uncoreRecipeKey(shape: LampShape): NamespacedKey = key("uncore_${shape.blockKeyPrefix}")

    private fun key(name: String): NamespacedKey = NamespacedKey(RebarIlluminationAddon.instance, name)
}
