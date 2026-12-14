package io.github.rebarillumination

import io.github.pylonmc.rebar.block.RebarBlock
import io.github.rebarillumination.block.AbstractLampBlock
import io.github.rebarillumination.util.LampColor
import org.bukkit.Material

object RebarIlluminationBlocks {

    fun initialize() {
        // 每种形状注册一个不带颜色后缀的方块 key，供合并物品放置。
        // 方块灯（usesDirectStainedGlass）的外壳就是方块本身，基础材质用默认白色染色玻璃；
        // 其余形状方块为 STRUCTURE_VOID（不可见），颜色由展示实体承载。
        LampShape.entries.forEach { shape ->
            val mergedMaterial = if (shape.usesDirectStainedGlass) {
                LampVariants.templateColor().stainedGlassMaterial
            } else {
                Material.STRUCTURE_VOID
            }
            RebarBlock.register(shape.blockClass.java, mergedMaterial, LampVariants.mergedKey(shape))
        }

        // 老存档里每色独立的方块 key 仍然全部注册，保证旧方块可正常加载。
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
