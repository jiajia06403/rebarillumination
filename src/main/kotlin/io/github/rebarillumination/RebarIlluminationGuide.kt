package io.github.rebarillumination

import io.github.pylonmc.rebar.content.guide.RebarGuide
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage
import io.github.pylonmc.rebar.registry.RebarRegistry
import io.github.rebarillumination.util.LampColor
import org.bukkit.Material

object RebarIlluminationGuide {

    private val illuminationRoot = SimpleStaticGuidePage(LampKeys.ROOT)

    private val illumarPage = SimpleStaticGuidePage(LampKeys.ILLUMAR_GUIDE_PAGE)

    /** 形状 -> 其所在的指南页（页 key 由 [LampKeys.guidePageKey] 统一生成）。 */
    private val shapePages: Map<LampShape, SimpleStaticGuidePage> =
        LampShape.entries.associateWith { SimpleStaticGuidePage(LampKeys.guidePageKey(it)) }

    fun initialize() {
        val standardColors = LampColor.entries.filter { it != LampColor.RAINBOW && it != LampColor.COLORLESS }
        val colorGroups = listOf(standardColors, listOf(LampColor.RAINBOW), listOf(LampColor.COLORLESS))

        colorGroups.forEach { colors ->
            colors.forEach { color ->
                // 无色灯没有荧石粉，对应 item 未注册，?.let 会自然跳过。
                RebarRegistry.ITEMS[LampKeys.illumarKey(color)]?.createNewItemStack()?.let { illumarPage.addItem(it) }
                LampShape.entries.forEach { shape ->
                    val stack = if (LampVariants.isMerged(shape)) {
                        // 合并形状：仍逐色展示，但每色是同一物品 key + 不同 PDC 的变体 stack。
                        LampVariants.coloredStack(shape, color)
                    } else {
                        RebarRegistry.ITEMS[shape.blockKey(color)]?.createNewItemStack()
                    }
                    stack?.let { shapePages[shape]?.addItem(it) }
                }
            }
        }

        illuminationRoot.addPage(Material.GLOWSTONE_DUST, illumarPage)
        illuminationRoot.addPage(Material.SEA_LANTERN, shapePages.getValue(LampShape.LAMP))
        illuminationRoot.addPage(Material.END_ROD, shapePages.getValue(LampShape.PILLAR))
        illuminationRoot.addPage(Material.END_ROD, shapePages.getValue(LampShape.BAR))
        illuminationRoot.addPage(Material.LANTERN, shapePages.getValue(LampShape.SPHERE))
        illuminationRoot.addPage(Material.TORCH, shapePages.getValue(LampShape.PATCH))

        RebarGuide.rootPage.addPage(Material.GLOWSTONE, illuminationRoot)
    }
}
