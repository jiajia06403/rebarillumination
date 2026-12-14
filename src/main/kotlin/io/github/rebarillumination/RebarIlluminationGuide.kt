package io.github.rebarillumination

import io.github.pylonmc.rebar.content.guide.RebarGuide
import io.github.pylonmc.rebar.guide.pages.base.SimpleStaticGuidePage
import io.github.pylonmc.rebar.registry.RebarRegistry
import io.github.rebarillumination.guide.LampVariantButton
import io.github.rebarillumination.util.LampColor
import org.bukkit.Material
import org.bukkit.inventory.ItemStack

object RebarIlluminationGuide {

    private val illuminationRoot = SimpleStaticGuidePage(LampKeys.ROOT)

    private val illumarPage = SimpleStaticGuidePage(LampKeys.ILLUMAR_GUIDE_PAGE)

    /** 形状 -> 其所在的指南页（页 key 由 [LampKeys.guidePageKey] 统一生成）。 */
    private val shapePages: Map<LampShape, SimpleStaticGuidePage> =
        LampShape.entries.associateWith { SimpleStaticGuidePage(LampKeys.guidePageKey(it)) }

    /**
     * 各形状指南页按钮的无资源包回退图标。
     *
     * 装了资源包时这些按钮会显示为对应形状的灯具模型；没装资源包时回退到这里的原版物品图标。
     * 五种形状必须使用互不相同的材质（此前柱灯与条灯共用 END_ROD，没装资源包的玩家无法区分）。
     */
    private fun shapeFallbackIcon(shape: LampShape): Material = when (shape) {
        LampShape.LAMP -> Material.SEA_LANTERN
        LampShape.PILLAR -> Material.END_ROD
        LampShape.BAR -> Material.BLAZE_ROD
        LampShape.SPHERE -> Material.LANTERN
        LampShape.PATCH -> Material.TORCH
    }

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

        // 指南导航图标统一改用本插件物品：荧石粉页用白色荧石粉实物，
        // 形状页用对应形状的灯具（无资源包时回退到 shapeFallbackIcon 的原版图标）。
        val illumarIcon = RebarRegistry.ITEMS[LampKeys.illumarKey(LampColor.WHITE)]
            ?.createNewItemStack() ?: ItemStack.of(Material.GLOWSTONE_DUST)
        illuminationRoot.addPage(illumarIcon, illumarPage)
        LampShape.entries.forEach { shape ->
            illuminationRoot.addPage(
                LampVariants.guideIcon(shape, shapeFallbackIcon(shape)),
                shapePages.getValue(shape)
            )
        }

        // 插件在指南根页的入口也使用方块灯图标（无资源包时回退到荧石）。
        RebarGuide.rootPage.addPage(
            LampVariants.guideIcon(LampShape.LAMP, Material.GLOWSTONE),
            illuminationRoot
        )
    }
}
