package io.github.rebarillumination

import io.github.pylonmc.rebar.block.RebarBlock
import io.github.rebarillumination.block.AbstractLampBlock
import io.github.rebarillumination.util.LampColor
import org.bukkit.Material

object RebarIlluminationBlocks {

    fun initialize() {
        // 试点：合并形状额外注册一个不带颜色后缀的方块 key，供合并物品放置。
        // 老存档里每色独立的方块 key 仍然全部注册（见下方循环），保证旧方块可正常加载。
        val merged = LampVariants.MERGED_SHAPE
        RebarBlock.register(merged.blockClass.java, Material.STRUCTURE_VOID, LampVariants.mergedKey(merged))

        // 遍历所有颜色 × 所有形状，集中登记方块。
        // 形状对应的 key 前缀、方块类、是否使用真实染色玻璃都在 LampShape 中登记，
        // 新增形状无需改动此处。
        LampColor.entries.forEach { color ->
            LampShape.entries.forEach { shape ->
                val material = if (shape.usesDirectStainedGlass) {
                    color.stainedGlassMaterial
                } else {
                    Material.STRUCTURE_VOID
                }
                RebarBlock.register(shape.blockClass.java, material, shape.blockKey(color))
            }
        }
    }
}
