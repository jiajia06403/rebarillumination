package io.github.rebarillumination

import io.github.pylonmc.rebar.item.RebarItem
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder
import io.github.rebarillumination.item.IllumarItem
import io.github.rebarillumination.util.LampColor
import net.kyori.adventure.text.Component
import org.bukkit.Material

object RebarIlluminationItems {

    /**
     * 共享 lore 的翻译键（相对 addon 命名空间）。
     *
     * Rebar 默认按 `<ns>.item.<物品 key>.lore` 给每个物品单独取 lore，
     * 这里在构造模板时把 lore 覆盖成**同一个 translatable key**：
     * 颜色/形状只影响名字，lore 文本全服共用，语言文件里各保留一条即可。
     */
    private const val LAMP_LORE_SUFFIX = "item.lamp_generic.lore"
    private const val ILLUMAR_LORE_SUFFIX = "item.illumar_generic.lore"

    private fun ItemStackBuilder.useSharedLore(namespace: String, suffix: String): ItemStackBuilder =
        clearLore().lore(Component.translatable("$namespace.$suffix"))

    fun initialize() {
        // 每种形状只注册 1 个物品 key，颜色交由物品 PDC 决定。
        // 模板本身带默认色（白色）的 ITEM_MODEL 与 PDC，实际变体由 LampVariants.coloredStack 生成。
        LampShape.entries.forEach { shape ->
            val mergedKey = LampVariants.mergedKey(shape)
            val base = ItemStackBuilder.rebar(Material.STRUCTURE_VOID, mergedKey)
                .useSharedLore(mergedKey.namespace, LAMP_LORE_SUFFIX)
                .build()
            val template = LampVariants.templateStack(shape, base, LampVariants.templateColor())
            RebarItem.register(shape.itemClass.java, template).withBlock(mergedKey)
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
}
