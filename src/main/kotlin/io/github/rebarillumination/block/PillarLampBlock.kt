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
        addEntity(ENTITY_SHELL, ItemDisplayBuilder()
            .itemStack(ItemStack(lampColor.stainedGlassMaterial))
            .transformation(createTransforms().first.buildForItemDisplay())
            .build(getDisplayEntityLocation()))

        spawnLightDisplay()
    }

    /** 灯芯与外壳同向，只是更细更短。 */
    override fun createLightTransform(): TransformBuilder = createTransforms().second

    /**
     * 外壳 / 灯芯的几何变换（未 build）。
     *
     * 两者只差比例，共用同一套朝向推导，避免朝向逻辑写两遍而漂移。
     */
    private fun createTransforms(): Pair<TransformBuilder, TransformBuilder> {
        val shellTransform = TransformBuilder()
        val lightTransform = TransformBuilder()

        // 根据朝向把柱体长轴旋转到目标方向，长轴始终在 Y 方向（默认竖直）。
        when (facing) {
            BlockFace.NORTH -> {
                shellTransform.rotate(Math.PI / 2, 0.0, 0.0)
                lightTransform.rotate(Math.PI / 2, 0.0, 0.0)
            }
            BlockFace.SOUTH -> {
                shellTransform.rotate(-Math.PI / 2, 0.0, 0.0)
                lightTransform.rotate(-Math.PI / 2, 0.0, 0.0)
            }
            BlockFace.EAST -> {
                shellTransform.rotate(0.0, 0.0, -Math.PI / 2)
                lightTransform.rotate(0.0, 0.0, -Math.PI / 2)
            }
            BlockFace.WEST -> {
                shellTransform.rotate(0.0, 0.0, Math.PI / 2)
                lightTransform.rotate(0.0, 0.0, Math.PI / 2)
            }
            BlockFace.DOWN -> {
                shellTransform.rotate(Math.PI, 0.0, 0.0)
                lightTransform.rotate(Math.PI, 0.0, 0.0)
            }
            else -> { /* UP：无需旋转 */ }
        }

        val length = shellLength.toFloat()
        shellTransform.scale(0.301f, length, 0.301f)
        lightTransform.scale(0.2f, 0.6f, 0.2f)

        return Pair(shellTransform, lightTransform)
    }
}
