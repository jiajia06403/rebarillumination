package io.github.rebarillumination

import io.github.pylonmc.rebar.item.RebarItem
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder
import io.github.rebarillumination.item.IllumarItem
import io.github.rebarillumination.util.LampColor
import io.papermc.paper.datacomponent.DataComponentTypes
import net.kyori.adventure.text.Component
import org.bukkit.Material

object RebarIlluminationItems {

    /**
     * 共享 lore 的翻译键（相对 addon 命名空间）。
     *
     * Rebar 默认按 `<ns>.item.<物品 key>.lore` 给每个物品单独取 lore
     * （见 `ItemStackBuilder.defaultTranslatableLore`），于是 90 个灯就要在语言文件里
     * 抄 90 遍一模一样的文本。这里在构造模板时把 lore 覆盖成**同一个 translatable key**：
     * 颜色/形状只影响名字，lore 文本全服共用，语言文件里各保留一条即可。
     *
     * 仍走 translatable 而不是静态文本，是因为 `RebarTranslator.translateItem` 会按
     * 玩家语言渲染 `key` 以 addon 命名空间开头的 translatable 组件，per-player 多语言不受影响。
     */
    private const val LAMP_LORE_SUFFIX = "item.lamp_generic.lore"
    private const val ILLUMAR_LORE_SUFFIX = "item.illumar_generic.lore"

    private fun ItemStackBuilder.useSharedLore(namespace: String, suffix: String): ItemStackBuilder =
        clearLore().lore(Component.translatable("$namespace.$suffix"))

    fun initialize() {
        // 注册各颜色的灯物品（方块类）。
        LampColor.entries.forEach { color ->
            LampShape.entries.forEach { shape ->
                val key = shape.blockKey(color)
                val builder = if (shape.usesDirectStainedGlass) {
                    // 普通灯：物品直接使用染色玻璃材质。
                    ItemStackBuilder.rebar(color.stainedGlassMaterial, key)
                } else {
                    // 其余形状：方块为 STRUCTURE_VOID（不可见），物品借由 ITEM_MODEL 展示染色玻璃外观。
                    ItemStackBuilder.rebar(Material.STRUCTURE_VOID, key)
                        .set(DataComponentTypes.ITEM_MODEL, color.stainedGlassMaterial.key)
                }
                val template = builder
                    .useSharedLore(key.namespace, LAMP_LORE_SUFFIX)
                    .build()
                RebarItem.register(shape.itemClass.java, template).withBlock(key)
            }
        }

        // 注册荧石粉物品（无色灯没有荧石粉，排除之）。
        LampColor.entries.filter { it.hasIllumar }.forEach { color ->
            val illumarKey = LampKeys.illumarKey(color)
            // 荧石粉不放置方块，无需 withBlock。
            val illumarTemplate = ItemStackBuilder.rebar(color.dyeMaterial, illumarKey)
                .useSharedLore(illumarKey.namespace, ILLUMAR_LORE_SUFFIX)
                .build()
            RebarItem.register(IllumarItem::class.java, illumarTemplate)
        }
    }
}
