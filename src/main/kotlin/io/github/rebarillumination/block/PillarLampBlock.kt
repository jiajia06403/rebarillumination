package io.github.rebarillumination.block

import io.github.pylonmc.rebar.block.context.BlockCreateContext
import io.github.pylonmc.rebar.entity.display.ItemDisplayBuilder
import io.github.pylonmc.rebar.entity.display.transform.TransformBuilder
import io.github.rebarillumination.LampShape
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataContainer

/**
 * 柱状灯：长轴沿朝向的柱体，外壳 + 光源核心两层展示实体。
 */
class PillarLampBlock(
    block: Block,
    context: BlockCreateContext
) : AbstractLampBlock(block, context, LampShape.PILLAR) {

    /** 外壳长轴长度：柱体始终沿朝向摆放，故灯具沿朝向轴的厚度即该长度。 */
    private val shellLength: Double = 0.801

    override val shellHalfDepth: Double
        get() = shellLength / 2

    @Suppress("unused")
    constructor(block: Block, pdc: PersistentDataContainer) : this(
        block,
        BlockCreateContext.Default(block = block, facing = BlockFace.UP, facingVertical = BlockFace.UP)
    ) {
        readState(pdc)
    }

    override fun spawnDisplayEntities() {
        // 长轴统一放到局部 Z（对准 facing），与灯芯同一朝向约定。
        addEntity(ENTITY_SHELL, ItemDisplayBuilder()
            .itemStack(ItemStack(lampColor.stainedGlassMaterial))
            .transformation(
                TransformBuilder()
                    .lookAlong(facing)
                    .scale(0.301f, 0.301f, shellLength.toFloat())
                    .buildForItemDisplay()
            )
            .build(getDisplayEntityLocation()))

        spawnLightDisplay()
    }

    /** 灯芯与外壳同向：局部 Z 为长轴并对准 [facing] 轴，模型正面朝 [facing]，只是更细更短。 */
    override fun createLightTransform(): TransformBuilder =
        coreOrientation(facing).scale(0.2f, 0.2f, 0.6f)
}
