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
 * 条状灯：水平或竖直放置的柱状灯体。
 *
 * [facing] 为水平方向时灯体贴墙竖放（柱体沿世界 Y 轴），为 UP / DOWN 时灯体沿
 * 放置时记录的水平朝向（[horizontalFacing]）横放。灯芯沿用外壳朝向，并让正面朝外。
 */
class BarLampBlock(
    block: Block,
    context: BlockCreateContext
) : AbstractLampBlock(block, context, LampShape.BAR) {

    /** 外壳横截面边长，即灯具沿朝向轴的厚度（水平、竖直放置都一样）。 */
    private val shellThickness: Double = 0.201

    override val shellHalfDepth: Double
        get() = shellThickness / 2

    @Suppress("unused")
    constructor(block: Block, pdc: PersistentDataContainer) : this(
        block,
        BlockCreateContext.Default(block = block, facing = BlockFace.UP, facingVertical = BlockFace.UP)
    ) {
        readState(pdc)
    }

    override fun spawnDisplayEntities() {
        addEntity(ENTITY_SHELL, ItemDisplayBuilder()
            .itemStack(ItemStack(lampColor.stainedGlassMaterial))
            .transformation(createTransforms().first.buildForItemDisplay())
            .build(getDisplayEntityLocation()))

        spawnLightDisplay()
    }

    /** 灯芯沿用与外壳相同的朝向，只是尺寸更细。 */
    override fun createLightTransform(): TransformBuilder = createTransforms().second

    /**
     * 外壳 / 灯芯的几何变换（未 build）。
     *
     * 两者共用同一套朝向推导，避免朝向逻辑写两遍而漂移。
     */
    private fun createTransforms(): Pair<TransformBuilder, TransformBuilder> =
        if (facing.modY == 0) {
            horizontalTransforms()
        } else {
            verticalTransforms()
        }

    /** 贴墙竖放（facing 为水平方向）：柱体竖直，灯芯正面朝 [facing]。 */
    private fun horizontalTransforms(): Pair<TransformBuilder, TransformBuilder> {
        val thickness = shellThickness.toFloat()
        val shellTransform = TransformBuilder()
            .lookAlong(facing)
            .scale(thickness, 0.801f, thickness)

        val lightTransform = coreOrientation(facing)
            .scale(0.12f, 0.6f, 0.12f)

        return Pair(shellTransform, lightTransform)
    }

    /** 横放（facing 为 UP/DOWN）：柱体沿 [horizontalFacing] 水平摆放，灯芯正面朝 [horizontalFacing]。 */
    private fun verticalTransforms(): Pair<TransformBuilder, TransformBuilder> {
        val thickness = shellThickness.toFloat()
        val shellTransform = TransformBuilder()
            .lookAlong(horizontalFacing)
            .scale(thickness, thickness, 0.801f)

        val lightTransform = coreOrientation(horizontalFacing)
            .scale(0.12f, 0.12f, 0.6f)

        return Pair(shellTransform, lightTransform)
    }
}
