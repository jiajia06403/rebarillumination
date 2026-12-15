package io.github.rebarillumination

import io.github.pylonmc.rebar.item.RebarItemSchema
import io.github.rebarillumination.util.LampColor
import io.github.rebarillumination.util.LampCore
import org.bukkit.Keyed
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.CraftItemEvent
import org.bukkit.event.inventory.PrepareItemCraftEvent
import org.bukkit.inventory.ItemStack

/**
 * 改色 / 洗白 / 换灯芯 / 取回灯芯配方的动态结果与旧灯芯返还。
 *
 * 背景：原版合成结果是一个固定 stack，而这几类配方都需要「保留输入灯的另一个属性」：
 *  - 改色：保留灯芯，只换颜色；
 *  - 洗白：保留灯芯，颜色变无色；
 *  - 换灯芯：保留颜色，只换灯芯（输入无芯灯时等于「装芯」）；
 *  - 取灯芯：保留颜色，灯芯置空（输入无芯灯时结果置空，不做无意义消耗）。
 * 因此配方只负责「按类型匹配原料」（见 [RebarIlluminationRecipes.lampSourceChoiceOf]），
 * 真正结果在 [onPrepareCraft] 里按矩阵中实际灯 stack 的颜色 / 灯芯重算。
 *
 * 旧灯芯返还：原版水桶返还空桶由 `BucketItem` 硬编码、且返还物固定，Paper 也未暴露合成返还组件
 * （只有作用于「使用」的 `USE_REMAINDER`），无法直接复用；且旧灯芯随灯而变，必须按 stack 计算。
 * 故在 [onCraft] 合成后把旧灯芯方块放进玩家背包（放不下则掉落），效果与水桶返还一致；
 * 输入是无芯灯（[LampCore.EMPTY]）时没有旧芯，跳过返还。
 */
object LampRecipeListener : Listener {

    private const val NS = "rebarillumination"

    /** Rebar 为每条配方自动注册的 dummy 配方前缀。 */
    private const val DUMMY_PREFIX = "internal_dummy_"

    /** 改色 / 洗白配方前缀（`recolor_<形状>_<颜色>` / `wash_<形状>`）。 */
    private const val RECOLOR_PREFIX = "recolor_"
    private const val WASH_PREFIX = "wash_"

    /** 换灯芯配方前缀（`recore_<形状>_<灯芯>`）。 */
    private const val RECORE_PREFIX = "recore_"

    /** 取回灯芯配方前缀（`uncore_<形状>`）。 */
    private const val UNCORE_PREFIX = "uncore_"

    private val mergedKeyToShape: Map<NamespacedKey, LampShape> by lazy {
        LampShape.entries.associateBy { LampVariants.mergedKey(it) }
    }

    /**
     * Rebar 在本事件 `LOWEST` 阶段已把结果设为配方自身结果（或置空表示未研究 / 不匹配）。
     * 这里在 `HIGHEST` 覆盖为按输入灯重算的变体 stack；结果为 null 时不动，避免绕过研究校验。
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    fun onPrepareCraft(event: PrepareItemCraftEvent) {
        val rawKey = normalizeKey(event.recipe as? Keyed) ?: return
        if (rawKey.namespace != NS) return

        val inventory = event.inventory
        if (inventory.result == null) return

        val lamp = inventory.matrix.firstOrNull { LampVariants.isVariantStack(it) } ?: return
        val (color, core) = LampVariants.variantOf(lamp) ?: return
        val shape = shapeOf(lamp) ?: return

        LampConfig.debugLog { "配方预览 ${rawKey.asString()}：${shape.name}/$color/$core" }

        // 同属性等于「无变化」时把结果置空，避免玩家白白消耗原料（改色前的实现靠「排除同色原料」达到同样效果）。
        val newResult: ItemStack? = when {
            rawKey.key.startsWith(RECOLOR_PREFIX) -> {
                val target = parseColor(rawKey.key) ?: return
                if (target == color) null else LampVariants.variantStack(shape, target, core)
            }
            rawKey.key.startsWith(WASH_PREFIX) -> {
                if (color == LampColor.COLORLESS) null
                else LampVariants.variantStack(shape, LampColor.COLORLESS, core)
            }
            rawKey.key.startsWith(RECORE_PREFIX) -> {
                val target = parseCore(rawKey.key) ?: return
                if (target == core) null else LampVariants.variantStack(shape, color, target)
            }
            // 取芯：单原料配方，把灯单独放进合成格。已无芯时置空，避免白白消耗一次合成。
            rawKey.key.startsWith(UNCORE_PREFIX) -> {
                if (core.isEmpty) null else LampVariants.variantStack(shape, color, LampCore.EMPTY)
            }
            else -> return
        }

        inventory.result = newResult
    }

    /**
     * 换灯芯 / 取回灯芯不允许 shift 批量合成。
     *
     * shift 点击一次事件可能对应多次产出，而「旧灯芯返还」必须按次数逐份给，
     * 无法在单次事件里准确算份数；故在原料被消耗前取消，改成逐次点击。
     * 放在 `HIGHEST`（早于 [onCraft] 的 `MONITOR`），被取消后 [onCraft] 因 `ignoreCancelled` 不再返还。
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onCraftPre(event: CraftItemEvent) {
        val rawKey = normalizeKey(event.recipe as? Keyed) ?: return
        if (rawKey.namespace != NS || !isCoreRecipe(rawKey.key)) return
        if (event.isShiftClick) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onCraft(event: CraftItemEvent) {
        val rawKey = normalizeKey(event.recipe as? Keyed) ?: return
        if (rawKey.namespace != NS || !isCoreRecipe(rawKey.key)) return

        val player = event.whoClicked as? Player ?: return
        val lamp = event.inventory.matrix.firstOrNull { LampVariants.isVariantStack(it) } ?: return
        val oldCore = LampVariants.variantOf(lamp)?.second ?: return

        // 输入是无芯灯（装芯）时没有旧芯可还；EMPTY 也确实没有原料材质。
        val material = oldCore.recipeMaterial ?: return

        // 旧灯芯以方块物品形式返还；与原版水桶一致，合成后直接进背包，放不下则掉在脚下。
        val returned = ItemStack(material)
        LampConfig.debugLog { "玩家 ${player.name} 合成 ${rawKey.asString()}，返还旧灯芯 $material" }
        val leftovers = player.inventory.addItem(returned)
        leftovers.values.forEach { over -> player.world.dropItem(player.location, over) }
    }

    /** 换芯类配方（换灯芯 / 取回灯芯）：结果按输入灯重算，且都要返还旧芯，故共用同一套处理。 */
    private fun isCoreRecipe(key: String): Boolean =
        key.startsWith(RECORE_PREFIX) || key.startsWith(UNCORE_PREFIX)

    /**
     * 归一化配方 key。
     *
     * Rebar 为每条配方额外注册一个 `internal_dummy_<key>` 的 dummy 配方（MaterialChoice 宽匹配），
     * 原版先匹配到 dummy，再由 Rebar 校正；`PrepareItemCraftEvent.recipe` 多数情况下是 dummy。
     * 去掉前缀后才是我们注册的 `recolor_*` / `wash_*` / `recore_*` / `uncore_*`。
     */
    private fun normalizeKey(keyed: Keyed?): NamespacedKey? {
        val key = keyed?.key ?: return null
        val raw = key.key.removePrefix(DUMMY_PREFIX)
        return if (raw == key.key) key else NamespacedKey(key.namespace, raw)
    }

    private fun shapeOf(stack: ItemStack): LampShape? =
        RebarItemSchema.fromStack(stack)?.key?.let { mergedKeyToShape[it] }

    /**
     * 从 `recolor_<任何形状>_<color>` 解析目标颜色。
     *
     * 不依赖输入灯的形状：dummy 配方按材质匹配，`event.recipe` 可能是另一形状的同目标配方，
     * 故按「最长颜色名后缀」匹配（如 `light_blue` 优先于 `blue`）。
     */
    private fun parseColor(recipeKey: String): LampColor? =
        LampColor.entries
            .sortedByDescending { it.name.length }
            .firstOrNull { recipeKey.endsWith("_${it.name.lowercase()}") }

    /** 从 `recore_<任何形状>_<core>` 解析目标灯芯（同样按最长名后缀匹配）。 */
    private fun parseCore(recipeKey: String): LampCore? =
        LampCore.entries
            .sortedByDescending { it.name.length }
            .firstOrNull { recipeKey.endsWith("_${it.name.lowercase()}") }
}
