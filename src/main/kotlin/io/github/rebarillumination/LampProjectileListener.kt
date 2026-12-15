package io.github.rebarillumination

import io.github.pylonmc.rebar.block.BlockStorage
import io.github.rebarillumination.block.AbstractLampBlock
import org.bukkit.entity.AbstractWindCharge
import org.bukkit.entity.BreezeWindCharge
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.ProjectileHitEvent
import kotlin.math.floor

/**
 * 风弹爆炸时切换范围内所有灯具的开关状态。
 *
 * 只处理风弹（玩家风弹与旋风人风弹都继承 [AbstractWindCharge]），不使用玩家交互路径。
 * 与原版风爆一致：以爆点为中心，作用于半径 = 爆炸威力 × 2 的球体内的灯具
 * （玩家风弹威力 1.2 → 2.4 格，旋风人风弹威力 3.0 → 6.0 格），一次性全部切换。
 * 故障态与玩家潜行右键行为保持一致：不参与切换。
 */
object LampProjectileListener : Listener {

    /** 旋风人风弹（威力 3.0）与玩家风弹（威力 1.2）的爆炸威力比。 */
    private const val BREEZE_POWER_RATIO = 2.5

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onWindChargeHit(event: ProjectileHitEvent) {
        if (!LampConfig.windChargeToggle) return
        val windCharge = event.entity as? AbstractWindCharge ?: return

        // 原版球体半径 = 威力 × 2；配置以玩家风弹 2.4 格为基准，旋风人风弹按威力比放大。
        val baseRadius = LampConfig.windChargeToggleRadius
        val radius = if (windCharge is BreezeWindCharge) baseRadius * BREEZE_POWER_RATIO else baseRadius
        val radiusSq = radius * radius
        val center = windCharge.location
        val world = center.world ?: return

        // 灯具（如 STRUCTURE_VOID 外壳）可能没有碰撞箱，风弹会穿过去命中后方方块，
        // 因此不依赖 hitBlock，直接以爆点为中心的球体扫描全部灯具。
        val minX = floor(center.x - radius).toInt()
        val maxX = floor(center.x + radius).toInt()
        val minY = floor(center.y - radius).toInt()
        val maxY = floor(center.y + radius).toInt()
        val minZ = floor(center.z - radius).toInt()
        val maxZ = floor(center.z + radius).toInt()

        for (x in minX..maxX) {
            for (y in minY..maxY) {
                for (z in minZ..maxZ) {
                    // 以方块中心到爆点的距离判定，避免方块包围盒角点被多算。
                    val dx = x + 0.5 - center.x
                    val dy = y + 0.5 - center.y
                    val dz = z + 0.5 - center.z
                    if (dx * dx + dy * dy + dz * dz > radiusSq) continue
                    val lamp = BlockStorage.get(world.getBlockAt(x, y, z)) as? AbstractLampBlock ?: continue
                    toggleIfAllowed(lamp)
                }
            }
        }
    }

    private fun toggleIfAllowed(lamp: AbstractLampBlock) {
        if (!lamp.isFaulty) lamp.toggleLight()
    }
}
