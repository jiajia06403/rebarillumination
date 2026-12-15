package io.github.rebarillumination

import io.github.pylonmc.rebar.item.RebarItemSchema
import io.github.rebarillumination.util.LampColor
import io.github.rebarillumination.util.LampCore
import org.bukkit.NamespacedKey
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.inventory.InventoryOpenEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack

/**
 * 旧版本灯具数据迁移。
 *
 * 旧版本每种颜色是独立的 Rebar 物品 / 方块 key（如 `sphere_lamp_red`）；新版本每种形状只有一个 key
 * （如 `sphere_lamp`），颜色 / 灯芯存在 PDC。旧 key 仍注册（见 [RebarIlluminationItems] / [RebarIlluminationBlocks]），
 * 因此旧存档不会报错，但库存或容器里的旧物品需要转成新格式，才能与新配方 / 新指南一致。
 *
 * 迁移时机（读取到旧物品时）：
 *  - 玩家加入：背包 + 末影箱；
 *  - 打开容器：该容器内容；
 *  - 拾取掉落物：被拾取的那一件。
 *
 * 方块侧不做 key 重写（Rebar 无公开的「改方块 schema」API，强行破坏重建会触发掉落与事件副作用），
 * 而是通过 [io.github.rebarillumination.block.AbstractLampBlock] 的读写把颜色 / 灯芯归一化进方块 PDC，
 * 并在破坏时掉落新格式物品，实现平滑过渡。
 */
object LampMigration : Listener {

    /** 旧 key → (形状, 颜色)。 */
    private val legacyKeyToVariant: Map<NamespacedKey, Pair<LampShape, LampColor>> by lazy {
        buildMap {
            LampShape.entries.forEach { shape ->
                LampColor.entries.forEach { color ->
                    put(shape.blockKey(color), shape to color)
                }
            }
        }
    }

    /** 若 [stack] 是旧版灯具物品，返回对应的新格式 stack；否则返回 null。 */
    fun migrateStack(stack: ItemStack?): ItemStack? {
        if (stack == null || stack.isEmpty) return null
        val schema = RebarItemSchema.fromStack(stack) ?: return null
        val (shape, color) = legacyKeyToVariant[schema.key] ?: return null

        val core = LampVariants.coreFromPdc(stack.persistentDataContainer) ?: LampCore.DEFAULT
        val migrated = LampVariants.variantStack(shape, color, core) ?: return null
        migrated.amount = stack.amount
        LampConfig.debugLog { "迁移旧灯具物品 ${schema.key.asString()} -> ${shape.name}/${color.name}/$core" }
        return migrated
    }

    /** 迁移整个背包 / 容器中的旧灯具物品（保留槽位与数量）。 */
    fun migrateInventory(inventory: Inventory) {
        val contents = inventory.contents
        var changed = false
        for (index in contents.indices) {
            val migrated = migrateStack(contents[index]) ?: continue
            contents[index] = migrated
            changed = true
        }
        if (changed) inventory.contents = contents
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onJoin(event: PlayerJoinEvent) {
        val player = event.player
        migrateInventory(player.inventory)
        migrateInventory(player.enderChest)
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onInventoryOpen(event: InventoryOpenEvent) {
        migrateInventory(event.inventory)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPickup(event: EntityPickupItemEvent) {
        val item = event.item
        migrateStack(item.itemStack)?.let { item.itemStack = it }
    }
}
