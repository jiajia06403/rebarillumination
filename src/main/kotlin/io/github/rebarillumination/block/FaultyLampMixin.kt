package io.github.rebarillumination.block

import io.github.pylonmc.rebar.item.RebarItem
import io.github.rebarillumination.LampConfig
import io.github.rebarillumination.LampKeys
import io.github.rebarillumination.util.LampColor
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.persistence.PersistentDataContainer
import kotlin.random.Random

/**
 * 故障模式行为：燧石敲出故障、对应颜色荧石粉解除、空手右键随机修复。
 *
 * 状态存放在 [FaultState] 中（由实现方持有实例），本接口只负责行为。
 * 配置项统一由 [LampConfig] 提供，PDC 键统一由 [LampKeys] 提供。
 */
interface FaultyLamp {
    val block: Block
    val isLit: Boolean
    var lampColor: LampColor
    fun updateDisplayEntities()
    fun write(pdc: PersistentDataContainer)

    /** 故障状态（实现方提供实例，接口只做转发，避免把状态字段压进基类）。 */
    val fault: FaultState

    var isFaulty: Boolean
        get() = fault.active
        set(value) {
            fault.active = value
        }

    var faultyEndTick: Long
        get() = fault.endTick
        set(value) {
            fault.endTick = value
        }

    /**
     * 获取展示实体的位置（默认使用方块中心，子类可重写）
     */
    fun getDisplayEntityLocation(): Location {
        return block.location.toCenterLocation()
    }

    /**
     * 故障/修复粒子的扩散半径。默认与重构前一致（0.15）；方块灯等实心方块可重写放大，
     * 使粒子逸出方块边界而可见。生成中心始终为 [getDisplayEntityLocation]（方块中心）。
     */
    val faultParticleSpread: Double get() = 0.15

    /**
     * 故障/修复粒子的数量。默认与重构前一致（5）。
     */
    val faultParticleCount: Int get() = 5

    /**
     * 处理故障相关交互（由基类在非潜行右键时调用）。
     * NORMAL 阶段只负责拦截原版行为，MONITOR 阶段才真正改状态，避免一次点击触发两次。
     */
    fun handleFaultyModeInteraction(event: PlayerInteractEvent, priority: EventPriority) {
        if (!event.action.isRightClick || event.hand != EquipmentSlot.HAND) return

        val item = event.item ?: return
        val player = event.player

        // 燧石：点亮状态下敲出故障。
        if (item.type == Material.FLINT && !isFaulty) {
            if (priority == EventPriority.NORMAL) {
                event.setUseItemInHand(Event.Result.DENY)
                return
            }
            enableFaultyMode(player)
            return
        }

        if (!isFaulty) return
        val keyName = RebarItem.fromStack(item)?.key?.key ?: return
        val color = LampKeys.illumarColorByKeyName[keyName] ?: return
        // 只有对应颜色的荧石粉能修；其它颜色的荧石粉不处理，交还原版逻辑。
        if (color != lampColor) return

        if (priority == EventPriority.NORMAL) {
            event.setUseItemInHand(Event.Result.DENY)
            return
        }
        disableFaultyMode(player)
    }

    /** 故障状态下空手右键：按概率修复。返回 true 表示该次交互已被本逻辑接管。 */
    fun tryRightClickFix(event: PlayerInteractEvent, priority: EventPriority): Boolean {
        if (!isFaulty || !event.action.isRightClick || event.hand != EquipmentSlot.HAND) return false

        val item = event.item
        if (item != null && item.type != Material.AIR) return false

        if (priority == EventPriority.NORMAL) {
            event.setUseItemInHand(Event.Result.DENY)
            return true
        }

        if (Random.nextDouble() <= LampConfig.rightClickFixChance) {
            disableFaultyMode(event.player)
        } else {
            val displayLoc = getDisplayEntityLocation()
            event.player.playSound(displayLoc, Sound.BLOCK_ANVIL_LAND, 0.1f, 0.8f)
            event.player.spawnParticle(
                Particle.SMOKE, displayLoc,
                faultParticleCount, faultParticleSpread, faultParticleSpread, faultParticleSpread, 0.05
            )
        }
        return true
    }

    private fun enableFaultyMode(player: Player) {
        isFaulty = true
        LampConfig.debugLog { "玩家 ${player.name} 用燧石触发故障 @ ${block.location}" }
        val displayLoc = getDisplayEntityLocation()
        player.playSound(displayLoc, Sound.BLOCK_REDSTONE_TORCH_BURNOUT, 1.0f, 0.8f)
        player.spawnParticle(
            Particle.DUST, displayLoc,
            faultParticleCount, faultParticleSpread, faultParticleSpread, faultParticleSpread, 0.05,
            Particle.DustOptions(org.bukkit.Color.RED, 1.0f)
        )
        updateDisplayEntities()
    }

    private fun disableFaultyMode(player: Player) {
        fault.clear()
        LampConfig.debugLog { "玩家 ${player.name} 解除故障 @ ${block.location}" }

        val displayLoc = getDisplayEntityLocation()
        player.playSound(displayLoc, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.2f)
        player.spawnParticle(
            Particle.HAPPY_VILLAGER, displayLoc,
            faultParticleCount, faultParticleSpread, faultParticleSpread, faultParticleSpread, 0.05
        )
        updateDisplayEntities()
    }

    /** 由基类 tick 调用：随机故障的触发与到期恢复。 */
    fun tickFaultyMode() {
        if (!isLit || !isFaulty) return
        val currentTick = block.world.gameTime

        if (fault.isFaulting) {
            if (currentTick >= fault.endTick) {
                fault.endTick = 0
                LampConfig.debugLog { "随机故障到期恢复 @ ${block.location}" }
                updateDisplayEntities()
            }
            return
        }

        if (Random.nextDouble() <= LampConfig.faultChance) {
            val duration = Random.nextInt(LampConfig.minFaultDuration, LampConfig.maxFaultDuration + 1)
            fault.endTick = currentTick + duration * LampConfig.lampFaultTickInterval.toLong()
            LampConfig.debugLog { "触发随机故障 @ ${block.location}，持续 $duration 次检测" }
            updateDisplayEntities()
        }
    }

    fun isCurrentlyFaulty(): Boolean = fault.isFaulting
}
