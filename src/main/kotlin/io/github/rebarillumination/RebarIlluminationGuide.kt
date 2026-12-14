package io.github.rebarillumination

import io.github.pylonmc.rebar.content.guide.RebarGuide
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage
import io.github.pylonmc.rebar.registry.RebarRegistry
import io.github.rebarillumination.guide.LampVariantButton
import io.github.rebarillumination.util.LampColor
import org.bukkit.Material

object RebarIlluminationGuide {

    private val illuminationRoot = SimpleStaticGuidePage(LampKeys.ROOT)

    private val illumarPage = SimpleStaticGuidePage(LampKeys.ILLUMAR_GUIDE_PAGE)

    /** 形状 -> 其所在的指南页（页 key 由 [LampKeys.guidePageKey] 统一生成）。 */
    private val shapePages: Map<LampShape, SimpleStaticGuidePage> =
        LampShape.entries.associateWith { SimpleStaticGuidePage(LampKeys.guidePageKey(it)) }

    fun initialize() {
        // 先普通色、再彩虹、最后无色（无色灯没有荧石粉，单独成组排最后）。
        // 「普通色」用 hasIllumar 筛（无色是唯一没有荧石粉的颜色），不手写排除项。
        val standardColors = LampColor.entries.filter { it.hasIllumar && it != LampColor.RAINBOW }
        val colorGroups = listOf(standardColors, listOf(LampColor.RAINBOW), listOf(LampColor.COLORLESS))

        colorGroups.forEach { colors ->
            colors.forEach { color ->
                // 无色灯没有荧石粉，对应 item 未注册，?.let 会自然跳过。
                RebarRegistry.ITEMS[LampKeys.illumarKey(color)]?.createNewItemStack()?.let { illumarPage.addItem(it) }
                LampShape.entries.forEach { shape ->
                    // 逐色展示：同一物品 key + 不同 PDC 的变体 stack。
                    // 用自定义按钮而非 addItem，避免 Rebar 取物时丢弃 PDC（拿到白色模板）。
                    LampVariants.variantStack(shape, color)?.let { stack ->
                        shapePages[shape]?.addButton(LampVariantButton(stack))
                    }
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
