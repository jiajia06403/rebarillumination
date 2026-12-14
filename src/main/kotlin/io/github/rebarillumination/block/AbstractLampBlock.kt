package io.github.rebarillumination.block

import io.github.pylonmc.rebar.block.RebarBlock
import io.github.pylonmc.rebar.block.context.BlockBreakContext
import io.github.pylonmc.rebar.block.context.BlockCreateContext
import io.github.pylonmc.rebar.block.interfaces.BlockBreakRebarBlockHandler
import io.github.pylonmc.rebar.block.interfaces.DirectionalRebarBlock
import io.github.pylonmc.rebar.block.interfaces.EntityHolderRebarBlock
import io.github.pylonmc.rebar.block.interfaces.InteractRebarBlockHandler
import io.github.pylonmc.rebar.block.interfaces.TickingRebarBlock
import io.github.pylonmc.rebar.event.api.annotation.MultiHandler
import io.github.pylonmc.rebar.waila.WailaDisplay
import io.github.rebarillumination.LampConfig
import io.github.rebarillumination.LampKeys
import io.github.rebarillumination.LampShape
import io.github.rebarillumination.LampVariants
import io.github.rebarillumination.RebarIlluminationAddon
import io.github.rebarillumination.util.LampColor
import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.entity.ItemDisplay
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataContainer
import org.bukkit.persistence.PersistentDataType
import org.bukkit.util.Vector

/**
 * 所有灯具方块的公共基类。
 *
 * 重构前，LampBlock / BarLampBlock / PatchLampBlock / PillarLampBlock / SphereLampBlock
 * 五个类各自复制粘贴了大量相同逻辑（持久化读写、交互处理、开关灯音效、WAILA 文本、
 * tick 故障检测、掉落物、展示实体位置、生命周期回调等），每个类约 250–300 行，且多处
 * 出现“看起来一样实则略有偏差”的隐患（例如 SphereLampBlock 漏写 `setTickInterval`，
 * 各子类 PDC key、偏移量、音效参数各不相同且无统一约束）。
 *
 * 本基类把以上公共行为收口，子类只需提供形状相关的几何差异：
 *  - [shape]：所属 LampShape（决定注册 key 前缀，于构造时传入以避免父类初始化期访问子类属性）
 *  - [spawnDisplayEntities]：根据形状构建 shell / light 展示实体
 *  - [updateRainbowDisplay]：彩虹模式下的外观更新
 *  - 少量 open 参数（外壳半厚 [shellHalfDepth]、音效、掉落退路材质等）
 */
abstract class AbstractLampBlock(
    block: Block,
    context: BlockCreateContext,
    protected val shape: LampShape
) : RebarBlock(block, context),
    InteractRebarBlockHandler,
    BlockBreakRebarBlockHandler,
    EntityHolderRebarBlock,
    DirectionalRebarBlock,
    TickingRebarBlock,
    FaultyLamp,
    RainbowLamp {

    /**
     * 外壳沿朝向轴的半厚度（方块单位）。
     *
     * `-facing` 指向依附方块，依附面就是方块朝 `-facing` 的那个面。
     * 灯具收在**自己的方块格内**、只贴到依附面上：外壳靠依附面的一侧距该面留
     * [SURFACE_GAP]，中心因此自方块中心沿 `-facing` 推移
     * `0.5 - SURFACE_GAP - shellHalfDepth`。这样外壳不越过格子边界（不钻进依附方块），
     * 灯芯更薄且与外壳同心，自然也不会穿出。
     * 方块灯（[usesBlockTexture]）的外壳就是方块本身，保持 0。
     */
    protected open val shellHalfDepth: Double
        get() = 0.0

    /** 是否在方块本身上显示材质（true 表示使用真实染色玻璃，无需贴片实体）。 */
    protected open val usesBlockTexture: Boolean = false

    /** 用于判断“实体是否已存在”的主实体名（普通灯只有 light，其余形状有 shell）。 */
    protected open val primaryEntityName: String = ENTITY_SHELL

    /** 开关灯音效的音量与音高（各形状略有差别）。 */
    protected open val toggleSoundVolume: Float = 1.0f
    protected open val toggleSoundPitch: Float = 1.0f

    /** 当未注册对应物品时的掉落退路材质。 */
    protected open val fallbackDropMaterial: Material
        get() = Material.STRUCTURE_VOID


    // ---- 状态对象（由 FaultyLamp / RainbowLamp 的默认方法委托读写，基类不再堆字段） ----
    override val fault = FaultState()
    override val rainbow = RainbowState()

    override var isLit: Boolean = true
    override var lampColor: LampColor = LampColor.WHITE
    override var facing: BlockFace = context.facingVertical
    override var isRainbow: Boolean = false
    override var disableBlockTextureEntity: Boolean = false

    /**
     * 是否是无颜色后缀的合并方块 key。
     *
     * 老存档中的球形灯 key 仍带颜色后缀（如 `sphere_lamp_red`），必须继续按 key 解析颜色，
     * 不能走新 PDC 逻辑，否则老灯回载后全部变白。
     */
    private val isMergedKey: Boolean
        get() = LampVariants.isMerged(shape) && key.key == LampVariants.mergedKey(shape).key

    init {
        if (isMergedKey) {
            // 新合并方块：颜色来自放置它的物品 PDC。
            // create 路径 context.item 有值；load 路径为空，暂用默认色，随后 readState 覆盖。
            val color = context.item?.persistentDataContainer
                ?.let { LampVariants.colorFromPdc(it) }
                ?: LampVariants.templateColor()
            applyColor(color)
        } else {
            // key 形如 "{blockKeyPrefix}_{color}"，需连分隔下划线一起去掉，否则得到 "_red" 之类
            // 带前导下划线的字符串，fromName 匹配不到而回退成 WHITE，导致所有灯外壳变白。
            val colorName = key.key.removePrefix("${shape.blockKeyPrefix}_")
            applyColor(LampColor.fromName(colorName))
        }
    }

    /**
     * 统一写入颜色并据此设置 tick 间隔（驱动故障检测与彩虹换色）。彩虹灯按 gameTime 算颜色序号，
     * 换色精度受 tick 间隔限制，故取其与换色间隔的较小值，避免调大故障间隔后换色变粗。
     * 合并形状在 load 时颜色由 [readState] 二次覆盖，故必须走同一函数以同步 tick 间隔。
     */
    private fun applyColor(color: LampColor) {
        lampColor = color
        isRainbow = color == LampColor.RAINBOW
        val interval = if (isRainbow) {
            minOf(LampConfig.lampFaultTickInterval, LampConfig.rainbowColorChangeInterval)
        } else {
            LampConfig.lampFaultTickInterval
        }
        setTickInterval(interval)
    }

    /** 从持久化数据恢复公共状态；子类通过 [readPersistentData] 补充自身字段。 */
    protected fun readState(pdc: PersistentDataContainer) {
        // 合并方块 load 时 context.item 为空、init 里先用默认色，这里用持久化的颜色覆盖。
        // 老方块 key 带颜色后缀、init 已按 key 解析，PDC 中无 LAMP_COLOR，不受影响。
        if (LampVariants.isMerged(shape)) {
            LampVariants.colorFromPdc(pdc)?.let { applyColor(it) }
        }
        isLit = pdc.get(LampKeys.IS_LIT, PersistentDataType.BOOLEAN) ?: true
        facing = pdc.get(LampKeys.FACING, PersistentDataType.STRING)?.let { BlockFace.valueOf(it) } ?: BlockFace.UP
        readPersistentData(pdc)
        fault.load(
            pdc.get(LampKeys.IS_FAULTY, PersistentDataType.BOOLEAN) ?: false,
            pdc.get(LampKeys.FAULTY_END_TICK, PersistentDataType.LONG) ?: 0L
        )
    }

    /** 子类在此读取额外的持久化字段（如 BarLamp 的水平朝向）。 */
    protected open fun readPersistentData(pdc: PersistentDataContainer) {}

    override fun write(pdc: PersistentDataContainer) {
        // 合并方块颜色不在 key 里，必须落盘，否则回载后丢失。
        if (LampVariants.isMerged(shape)) {
            pdc.set(LampKeys.LAMP_COLOR, PersistentDataType.STRING, lampColor.name)
        }
        pdc.set(LampKeys.IS_LIT, PersistentDataType.BOOLEAN, isLit)
        pdc.set(LampKeys.FACING, PersistentDataType.STRING, facing.name)
        writePersistentData(pdc)
        pdc.set(LampKeys.IS_FAULTY, PersistentDataType.BOOLEAN, fault.active)
        pdc.set(LampKeys.FAULTY_END_TICK, PersistentDataType.LONG, fault.endTick)
    }

    /** 子类在此写入额外的持久化字段（如 BarLamp 的水平朝向）。 */
    protected open fun writePersistentData(pdc: PersistentDataContainer) {}

    // ---- 生命周期 ----
    override fun postInitialise() {
        syncMergedBlockType()
        if (!isHeldEntityPresent(primaryEntityName)) {
            spawnDisplayEntities()
        }
        if (!usesBlockTexture) disableBlockTextureEntity = true
        repositionDisplayEntities()
    }

    /**
     * 区块回载时重建展示实体坐标即可；彩虹变色由 [tick] 自动续上，
     * 无需在此重启任何任务（旧实现只在 postInitialise 启动协程，回载后永久停色）。
     */
    override fun postLoad() {
        syncMergedBlockType()
        if (!usesBlockTexture) disableBlockTextureEntity = true
        repositionDisplayEntities()
        updateDisplayEntities()
        // 强制下一次 tick 重新计算颜色，避免沿用一个可能已过期的序号。
        lastRainbowColorIndex = -1
    }

    /**
     * 合并后的方块灯（[usesDirectStainedGlass]）外壳就是方块本身：
     * 注册时基础材质是默认白色玻璃，需按物品 PDC / 方块 PDC 中的颜色把方块类型切到对应染色玻璃。
     * 老存档的每色方块 key 本身材质已正确，无需改动；彩虹灯由 [updateRainbowDisplay] 在 tick 中继续换色。
     */
    private fun syncMergedBlockType() {
        if (isMergedKey && usesBlockTexture && block.type != lampColor.stainedGlassMaterial) {
            block.type = lampColor.stainedGlassMaterial
        }
    }

    /** 由子类实现：根据形状构建 shell / light 展示实体（在 create 构造器路径中调用）。 */
    protected abstract fun spawnDisplayEntities()

    // ---- 展示实体 ----
    /**
     * 彩虹换色的默认实现：把 [ENTITY_SHELL] 的材质换成目标颜色。
     * 4 个以展示实体呈现颜色的形状直接沿用；方块灯（[LampBlock]）覆写为改方块类型。
     */
    override fun updateRainbowDisplay(color: LampColor) {
        getHeldEntity(ItemDisplay::class.java, ENTITY_SHELL)
            ?.setItemStack(ItemStack(color.stainedGlassMaterial))
    }

    override fun updateDisplayEntities() {
        val lightDisplay = getHeldEntity(ItemDisplay::class.java, ENTITY_LIGHT)
        val displayMaterial = when {
            !isLit -> Material.NETHERITE_BLOCK
            isCurrentlyFaulty() -> Material.REDSTONE_BLOCK
            else -> Material.SEA_LANTERN
        }
        lightDisplay?.setItemStack(ItemStack(displayMaterial))
    }

    /**
     * 展示实体（外壳 + 灯芯）所在的精确位置：方块中心沿 `-facing`（朝向依附面）偏移。
     *
     * 偏移量 = 半边长 0.5 - 间隙 [SURFACE_GAP] - 外壳半厚 [shellHalfDepth]：
     * 灯具留在自己的方块格内、背面贴着依附面但留出间隙，既不越界钻进依附方块，
     * 也不与依附面共面（z-fighting）。方块灯的外壳就是方块自身，偏移保持 0。
     */
    override fun getDisplayEntityLocation(): Location {
        val offset = if (usesBlockTexture) 0.0 else (0.5 - SURFACE_GAP - shellHalfDepth).coerceAtLeast(0.0)
        val offsetVector = when (facing) {
            BlockFace.UP -> Vector(0.0, -offset, 0.0)
            BlockFace.DOWN -> Vector(0.0, offset, 0.0)
            BlockFace.NORTH -> Vector(0.0, 0.0, offset)
            BlockFace.SOUTH -> Vector(0.0, 0.0, -offset)
            BlockFace.EAST -> Vector(-offset, 0.0, 0.0)
            BlockFace.WEST -> Vector(offset, 0.0, 0.0)
            else -> Vector(0.0, 0.0, 0.0)
        }
        return block.location.toCenterLocation().add(offsetVector)
    }

    /**
     * 把已有的展示实体挪到 [getDisplayEntityLocation]。
     *
     * 展示实体的坐标持久化在区块里，老存档中的灯具仍停在被嵌进依附方块的旧位置，
     * 只在新建时定位无法修正，故初始化 / 区块回载时顺带校正。
     * 尽力而为：实体尚未加载时跳过（此时它仍在旧坐标，下次回载或开关灯时再校正）。
     */
    private fun repositionDisplayEntities() {
        val target = getDisplayEntityLocation()
        DISPLAY_ENTITY_NAMES.forEach { name ->
            val entity = getHeldEntity(name) ?: return@forEach
            val moved = entity.world != target.world || entity.location.distanceSquared(target) > 1.0e-6
            if (moved) {
                entity.teleport(target)
            }
        }
    }

    // ---- 交互 ----
    @MultiHandler(priorities = [EventPriority.NORMAL, EventPriority.MONITOR])
    override fun onInteractedWith(event: PlayerInteractEvent, priority: EventPriority) {
        if (!event.action.isRightClick
            || event.hand != EquipmentSlot.HAND
            || event.useInteractedBlock() == Event.Result.DENY) {
            return
        }

        // 故障模式下：潜行禁止切换；空手右键尝试修复。
        if (isFaulty) {
            if (event.player.isSneaking) {
                if (priority == EventPriority.NORMAL) {
                    event.setUseItemInHand(Event.Result.DENY)
                }
                return
            }
            if (tryRightClickFix(event, priority)) {
                return
            }
        }

        // 潜行右键：开关灯。
        if (event.player.isSneaking) {
            if (priority == EventPriority.NORMAL) {
                event.setUseItemInHand(Event.Result.DENY)
                return
            }
            toggleLight(event.player)
            return
        }

        handleFaultyModeInteraction(event, priority)
    }

    /**
     * 切换开关状态。玩家交互传 [player] 以获得仅该玩家听到的音效；
     * 风弹等非玩家触发源传 null，改为在灯具位置向周围播放。
     */
    fun toggleLight(player: Player? = null) {
        val previousLit = isLit
        isLit = !isLit
        updateDisplayEntities()

        val sound = if (previousLit) Sound.BLOCK_STONE_BUTTON_CLICK_OFF else Sound.BLOCK_STONE_BUTTON_CLICK_ON
        val location = getDisplayEntityLocation()
        if (player != null) {
            player.playSound(location, sound, toggleSoundVolume, toggleSoundPitch)
        } else {
            location.world.playSound(location, sound, toggleSoundVolume, toggleSoundPitch)
        }
    }

    // ---- 破坏 / 掉落 / tick ----
    override fun onPreBlockBreak(context: BlockBreakContext): Boolean {
        tryRemoveAllEntities()
        return true
    }

    override fun getDropItem(context: BlockBreakContext): ItemStack? {
        // 合并方块 defaultItem 是白色模板，必须按当前颜色现场重建，否则破坏后统一掉白色。
        if (LampVariants.isMerged(shape)) {
            LampVariants.coloredStack(shape, lampColor)?.let { return it }
        }
        defaultItem?.let { return it.createNewItemStack() }
        // 正常情况不会走到这里：只有物品注册失败（如被其他插件按 key 覆盖）才会没有默认物品。
        RebarIlluminationAddon.instance.logger.warning(
            "方块 ${key.asString()} 未关联物品，破坏后掉落 ${fallbackDropMaterial}（请在启动日志中查找对应的注册错误）"
        )
        return ItemStack(fallbackDropMaterial)
    }

    override fun getPickItem(player: Player): ItemStack? {
        // 创造/中键拾取同样要带色，避免拿到不变的白色模板。
        if (LampVariants.isMerged(shape)) {
            LampVariants.coloredStack(shape, lampColor)?.let { return it }
        }
        return super.getPickItem(player)
    }

    override fun tick() {
        // tick 仅对已加载区块生效，区块回载后自动恢复，无需额外重启逻辑。
        if (isFaulty) tickFaultyMode()
        if (isRainbow) tickRainbow()
    }

    // ---- WAILA ----
    override fun getWaila(player: Player): WailaDisplay? {
        val display = WailaDisplay.of(this, player)
        val status = when {
            isFaulty -> Component.translatable("rebarillumination.message.lamp.faulty_mode")
            isLit -> Component.translatable("rebarillumination.message.lamp.state_on")
            else -> Component.translatable("rebarillumination.message.lamp.state_off")
        }
        display.add(status)
        return display
    }

    companion object {
        /**
         * 外壳靠依附面的一侧与依附面之间的间隙（方块单位）。
         *
         * 不能为 0：两个面同深度会 z-fighting 闪烁。0.002（1/500 方块 ≈ 0.03 像素）近距离完全看不出缝隙，
         * 仍是 24 位深度缓冲在数十格内精度（约 1e-4 量级）的十倍以上；仅当贴近依附面的是玻璃等
         * 透明方块、隔着它远距离看背面时才可能出现极轻微闪烁。
         */
        private const val SURFACE_GAP: Double = 0.002

        /** 外壳展示实体名：承载颜色（彩虹换色改的是它的材质）。 */
        const val ENTITY_SHELL = "shell"

        /** 光源核心展示实体名：承载明暗/故障（开关灯改的是它的材质）。 */
        const val ENTITY_LIGHT = "light"

        /** 各形状的展示实体名（与子类 [spawnDisplayEntities] 中的命名一致）。 */
        private val DISPLAY_ENTITY_NAMES = listOf(ENTITY_SHELL, ENTITY_LIGHT)
    }
}
