package io.github.rebarillumination

import io.github.pylonmc.rebar.block.BlockStorage
import io.github.rebarillumination.block.AbstractLampBlock
import org.bukkit.block.Block
import org.bukkit.entity.AbstractWindCharge
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.ProjectileHitEvent

/**
 * 风弹命中灯具时切换开关状态。
 *
 * 只处理风弹（玩家风弹与旋风人风弹都实现 [AbstractWindCharge]），不使用玩家交互路径。
 * 故障态与玩家潜行右键行为保持一致：不参与切换。
 */
object LampProjectileListener : Listener {

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onWindChargeHit(event: ProjectileHitEvent) {
        if (!LampConfig.windChargeToggle) return
        if (event.entity !is AbstractWindCharge) return

        // 直接命中：方块灯（染色玻璃）走此路径。
        val hitBlock = event.hitBlock
        if (hitBlock != null) {
            val lamp = lampAt(hitBlock)
            if (lamp != null) {
                toggleIfAllowed(lamp)
                return
            }
        }

        // STRUCTURE_VOID 没有碰撞箱，风弹可能穿过灯具而命中背后的方块。
        // 以爆点附近最近的一盏灯兜底，且只切换一盏。
        val impact = event.entity.location
        var best: AbstractLampBlock? = null
        var bestDistance = Double.MAX_VALUE
        for (dx in -1..1) {
            for (dy in -1..1) {
                for (dz in -1..1) {
                    val block = impact.world.getBlockAt(impact.blockX + dx, impact.blockY + dy, impact.blockZ + dz)
                    val lamp = lampAt(block) ?: continue
                    val distance = block.location.toCenterLocation().distanceSquared(impact)
                    if (distance < bestDistance) {
                        best = lamp
                        bestDistance = distance
                    }
                }
            }
        }
        best?.let { toggleIfAllowed(it) }
    }

    private fun lampAt(block: Block): AbstractLampBlock? =
        BlockStorage.get(block) as? AbstractLampBlock

    private fun toggleIfAllowed(lamp: AbstractLampBlock) {
        if (lamp.isFaulty) {
            LampConfig.debugLog { "风弹命中故障灯 ${lamp.key.asString()} @ ${lamp.block.location}，忽略切换" }
            return
        }
        lamp.toggleLight()
        LampConfig.debugLog { "风弹命中 ${lamp.key.asString()} @ ${lamp.block.location}，切换开关" }
    }
}
