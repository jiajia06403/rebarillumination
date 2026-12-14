package io.github.rebarillumination

import io.github.pylonmc.rebar.item.builder.ItemStackBuilder
import io.github.pylonmc.rebar.item.research.Research
import io.github.pylonmc.rebar.registry.RebarRegistry
import io.github.rebarillumination.util.LampColor
import net.kyori.adventure.text.Component
import org.bukkit.Material
import org.bukkit.NamespacedKey

/**
 * 「基础照明」研究：一次性解锁全部荧石粉与全部灯具。
 *
 * 灯具已按形状合并为单个 Rebar 物品（颜色 / 灯芯由物品 PDC 决定），不再有「每色一个 key」，
 * 所以这里不需要再区分普通色、彩虹、无色，直接按形状解锁合并 key 即可；
 * 荧石粉仍是每色一个物品，直接向注册表取——无色灯没有荧石粉物品，查不到就跳过。
 */
object RebarIlluminationResearch {

    fun initialize() {
        val researchKey = LampKeys.ROOT

        val research = Research(
            key = researchKey,
            itemTemplate = ItemStackBuilder.rebar(Material.GLOWSTONE_DUST, researchKey).build(),
            name = Component.translatable("rebarillumination.research.illumination_basic"),
            cost = 50,
            unlocks = unlockedKeys()
        )

        research.register()
    }

    /**
     * 本研究的解锁集：所有已注册的荧石粉 + 每种形状的合并灯具 key。
     *
     * 荧石粉用「注册表里有才加」而不是按 [LampColor.hasIllumar] 过滤：
     * 前者与物品注册结果天然一致（与 `RebarIlluminationGuide` 的取物写法相同），
     * 也不会因为新增颜色忘了改过滤条件而漏解锁。
     */
    private fun unlockedKeys(): Set<NamespacedKey> = buildSet {
        LampColor.entries.forEach { color ->
            RebarRegistry.ITEMS[LampKeys.illumarKey(color)]?.let { add(it.key) }
        }
        LampShape.entries.forEach { add(LampVariants.mergedKey(it)) }
    }
}
