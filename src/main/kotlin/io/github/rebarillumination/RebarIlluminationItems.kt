package io.github.rebarillumination

import io.github.pylonmc.rebar.item.RebarItem
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder
import io.github.rebarillumination.item.IllumarItem
import io.github.rebarillumination.util.LampColor
import net.kyori.adventure.text.Component
import org.bukkit.Material

object RebarIlluminationItems {

    /** 荧石粉共享 lore 的翻译键（相对 addon 命名空间）。 */
    private const val ILLUMAR_LORE_SUFFIX = "item.illumar_generic.lore"

    private fun ItemStackBuilder.useSharedLore(namespace: String, suffix: String): ItemStackBuilder =
        clearLore().lore(Component.translatable("$namespace.$suffix"))

    fun initialize() {
        // 每种形状只注册 1 个物品 key，颜色 / 灯芯交由物品 PDC 决定。
        LampShape.entries.forEach { shape ->
            val mergedKey = LampVariants.mergedKey(shape)
            val base = ItemStackBuilder.rebar(mergedBaseMaterial(shape), mergedKey).build()
            val template = LampVariants.baseTemplate(shape, base)
            RebarItem.register(shape.itemClass.java, template).withBlock(mergedKey)
        }

        // 旧版本「每色一个 key」的物品仍然注册（隐藏于指南），用于识别旧存档物品并支撑迁移。
        // 它们仍关联各自的旧方块 key，避免 Rebar 的「物品材质 == 方块材质」校验失败。
        LampShape.entries.forEach { shape ->
            LampColor.entries.forEach { color ->
                val legacyKey = shape.blockKey(color)
                val baseMaterial = if (shape.usesDirectStainedGlass) {
                    color.stainedGlassMaterial
                } else {
                    Material.STRUCTURE_VOID
                }
                val base = ItemStackBuilder.rebar(baseMaterial, legacyKey).build()
                val template = LampVariants.templateStack(shape, base, color)
                RebarItem.register(shape.itemClass.java, template)
                    .withBlock(legacyKey)
                    .hideFromGuide()
            }
        }

        // 注册荧石粉物品（无色灯没有荧石粉，排除之）。
        LampColor.entries.filter { it.hasIllumar }.forEach { color ->
            val illumarKey = LampKeys.illumarKey(color)
            val illumarTemplate = ItemStackBuilder.rebar(color.dyeMaterial, illumarKey)
                .useSharedLore(illumarKey.namespace, ILLUMAR_LORE_SUFFIX)
                .build()
            RebarItem.register(IllumarItem::class.java, illumarTemplate)
        }
    }

    /**
     * 合并物品的基础材质。
     *
     * 方块灯（[LampShape.usesDirectStainedGlass]）的方块材质是染色玻璃，物品必须同为玻璃材质，
     * 否则 Rebar 的 `prePlace` 会因「物品材质 != 方块材质」抛异常；颜色由 ITEM_MODEL 覆盖显示。
     * 其余形状方块为 STRUCTURE_VOID，物品也用 STRUCTURE_VOID。
     */
    private fun mergedBaseMaterial(shape: LampShape): Material =
        if (shape.usesDirectStainedGlass) {
            LampVariants.templateColor().stainedGlassMaterial
        } else {
            Material.STRUCTURE_VOID
        }
}
