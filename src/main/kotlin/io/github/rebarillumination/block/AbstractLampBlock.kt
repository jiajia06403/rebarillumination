package io.github.rebarillumination.block

import io.github.pylonmc.rebar.block.RebarBlock
import io.github.pylonmc.rebar.block.context.BlockBreakContext
import io.github.pylonmc.rebar.block.context.BlockCreateContext
import io.github.pylonmc.rebar.block.interfaces.BlockBreakRebarBlockHandler
import io.github.pylonmc.rebar.block.interfaces.DirectionalRebarBlock
import io.github.pylonmc.rebar.block.interfaces.EntityHolderRebarBlock
import io.github.pylonmc.rebar.block.interfaces.InteractRebarBlockHandler
import io.github.pylonmc.rebar.block.interfaces.TickingRebarBlock
import io.github.pylonmc.rebar.entity.display.BlockDisplayBuilder
import io.github.pylonmc.rebar.entity.display.transform.TransformBuilder
import io.github.pylonmc.rebar.event.api.annotation.MultiHandler
import io.github.pylonmc.rebar.waila.WailaDisplay
import io.github.rebarillumination.LampConfig
import io.github.rebarillumination.LampKeys
import io.github.rebarillumination.LampShape
import io.github.rebarillumination.LampVariants
import io.github.rebarillumination.RebarIlluminationAddon
import io.github.rebarillumination.util.LampColor
import io.github.rebarillumination.util.LampCore
import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.data.BlockData
import org.bukkit.entity.BlockDisplay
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

    /** 灯芯（方块 PDC 持久化；create 时来自放置物品）。[LampCore.EMPTY] 表示无灯芯。 */
    var lampCore: LampCore = LampCore.DEFAULT

    override var facing: BlockFace = context.facingVertical

    /**
     * 放置时的水平朝向（NORTH / SOUTH / EAST / WEST）。
     *
     * [facing] 为 UP / DOWN 时（例如方块灯放在地面 / 天花板）无法表达绕竖直轴的朝向，
     * 灯芯改按本字段定向（见 [coreFront]）。老存档缺失时回退为水平 [facing] 或 NORTH。
     */
    var horizontalFacing: BlockFace = context.facing

    override var isRainbow: Boolean = false
    override var disableBlockTextureEntity: Boolean = false

    /**
     * 灯芯正面应朝向的方向：水平 [facing] 优先；竖直朝向（UP / DOWN）时用 [horizontalFacing]。
     *
     * 适用于不依赖灯体长轴的形状（方块灯、条状灯）；贴片 / 球形 / 柱状灯的几何本身沿
     * [facing] 摆放，灯芯朝向直接用 [facing]（见各子类 [createLightTransform]）。
     */
    protected val coreFront: BlockFace
        get() = if (facing.modY == 0) facing else horizontalFacing

    /**
     * 是否是无颜色后缀的合并方块 key。
     *
     * 老存档中的灯具 key 仍带颜色后缀（如 `sphere_lamp_red`，只注册不再新建），
     * 必须继续按 key 解析颜色、不走新 PDC 逻辑，否则老灯回载后全部变白。
     */
    private val isMergedKey: Boolean
        get() = key.key == LampVariants.mergedKey(shape).key

    init {
        if (isMergedKey) {
            // 新合并方块：颜色 / 灯芯来自放置它的物品 PDC。
            // create 路径 context.item 有值；load 路径为空，暂用默认值，随后 readState 覆盖。
            val itemPdc = context.item?.persistentDataContainer
            applyColor(
                itemPdc?.let { LampVariants.colorFromPdc(it) } ?: LampVariants.templateColor()
            )
            lampCore = itemPdc?.let { LampVariants.coreFromPdc(it) } ?: LampCore.DEFAULT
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
        // load 时 context.item 为空、init 里先用模板色，这里用持久化的颜色覆盖。
        // 老方块 key 带颜色后缀、init 已按 key 解析，PDC 中无 LAMP_COLOR，不会被覆盖。
        LampVariants.colorFromPdc(pdc)?.let { applyColor(it) }
        LampVariants.coreFromPdc(pdc)?.let { lampCore = it }
        isLit = pdc.get(LampKeys.IS_LIT, PersistentDataType.BOOLEAN) ?: true
        facing = pdc.get(LampKeys.FACING, PersistentDataType.STRING)
            ?.let { runCatching { BlockFace.valueOf(it) }.getOrNull() } ?: BlockFace.UP
        horizontalFacing = pdc.get(LampKeys.HORIZONTAL_FACING, PersistentDataType.STRING)
            ?.let { runCatching { BlockFace.valueOf(it) }.getOrNull() }
            ?.takeIf { it.modY == 0 }
            ?: facing.takeIf { it.modY == 0 }
            ?: BlockFace.NORTH
        readPersistentData(pdc)
        fault.load(
            pdc.get(LampKeys.IS_FAULTY, PersistentDataType.BOOLEAN) ?: false,
            pdc.get(LampKeys.FAULTY_END_TICK, PersistentDataType.LONG) ?: 0L
        )
    }

    /** 子类在此读取额外的持久化字段（如 BarLamp 的水平朝向）。 */
    protected open fun readPersistentData(pdc: PersistentDataContainer) {}

    override fun write(pdc: PersistentDataContainer) {
        // 颜色 / 灯芯不在 key 里，必须落盘，否则回载后丢失。
        pdc.set(LampKeys.LAMP_COLOR, PersistentDataType.STRING, lampColor.name)
        pdc.set(LampKeys.LAMP_CORE, PersistentDataType.STRING, lampCore.name)
        pdc.set(LampKeys.IS_LIT, PersistentDataType.BOOLEAN, isLit)
        pdc.set(LampKeys.FACING, PersistentDataType.STRING, facing.name)
        pdc.set(LampKeys.HORIZONTAL_FACING, PersistentDataType.STRING, horizontalFacing.name)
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
        ensureLightDisplay()
        if (!usesBlockTexture) disableBlockTextureEntity = true
        repositionDisplayEntities()
    }

    /**
     * 区块回载时重建展示实体坐标即可；彩虹变色由 [tick] 自动续上，
     * 无需在此重启任何任务（旧实现只在 postInitialise 启动协程，回载后永久停色）。
     */
    override fun postLoad() {
        syncMergedBlockType()
        ensureLightDisplay()
        if (!usesBlockTexture) disableBlockTextureEntity = true
        repositionDisplayEntities()
        updateDisplayEntities()
        // 强制下一次 tick 重新计算颜色，避免沿用一个可能已过期的序号。
        lastRainbowColorIndex = -1
    }

    /**
     * 保证灯芯实体是 [BlockDisplay] 且存在。
     *
     * 旧版本灯芯是 `ItemDisplay`（只能显示方块物品，带不了 `lit` 状态），无法表达红石灯 / 铜灯的熄灭态；
     * 回载 / 放置时发现类型不对就删掉重建（UUID 变化一次）。实体尚未加载时删不掉，此时什么都不做，
     * 下次回载再处理 —— 宁可这一次仍是旧外观，也不重复生成实体。
     */
    private fun ensureLightDisplay() {
        val existing = getHeldEntity(ENTITY_LIGHT)
        when {
            existing is BlockDisplay -> return
            existing != null -> tryRemoveEntity(ENTITY_LIGHT)
            isHeldEntityPresent(ENTITY_LIGHT) -> return
        }
        spawnLightDisplay()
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

    /** 由子类实现：灯芯 [BlockDisplay] 的几何变换（尺寸 / 朝向，不含中心化平移）。 */
    protected abstract fun createLightTransform(): TransformBuilder

    /**
     * 灯芯变换的统一起点：让灯芯（方块模型）的正面朝向 [direction]。
     *
     * `lookAlong(direction)` 把局部 +Z 对准 [direction]；而原版方块模型的正面（如南瓜灯 /
     * 雕刻南瓜的鬼脸）默认在局部 -Z（`facing=north`），故再绕局部 Y 转 180°，使模型正面
     * 落到局部 +Z 上。之后各形状只需按自身几何继续 `scale`：局部 Z 即灯芯正面 / 厚度轴，
     * 局部 Y 保持世界竖直方向（水平朝向时），这样所有灯芯（含南瓜灯芯）都随灯的方向旋转。
     */
    protected fun coreOrientation(direction: BlockFace): TransformBuilder =
        TransformBuilder()
            .lookAlong(direction)
            .rotate(0.0, Math.PI, 0.0)

    // ---- 展示实体 ----
    /**
     * 彩虹换色的默认实现：把 [ENTITY_SHELL] 的材质换成目标颜色。
     * 4 个以展示实体呈现颜色的形状直接沿用；方块灯（[LampBlock]）覆写为改方块类型。
     */
    override fun updateRainbowDisplay(color: LampColor) {
        getHeldEntity(ItemDisplay::class.java, ENTITY_SHELL)
            ?.setItemStack(ItemStack(color.stainedGlassMaterial))
    }

    /**
     * 灯芯当前应显示的方块数据：空芯灯返回 null（灯芯视图改用空气，视觉上不可见），
     * 关灯用灯芯的熄灭态，故障用红石块，点亮用灯芯的亮态。
     *
     * 之所以用 `BlockData` 而不是 `Material`：红石灯 / 铜灯的熄灭态是**同一方块的 `lit=false`**，
     * 只能靠方块状态表达，而灯芯实体已经是 [BlockDisplay]（可带状态），故直接给方块数据。
     */
    protected fun lightBlockData(): BlockData? = when {
        lampCore.isEmpty -> null
        !isLit -> lampCore.unlitBlockData
        isCurrentlyFaulty() -> FAULT_BLOCK_DATA
        else -> lampCore.litBlockData
    }

    /**
     * 创建灯芯展示实体（[BlockDisplay]）。
     *
     * 各形状只需提供自己的几何变换 [createLightTransform]；`BlockDisplayBuilder.transformation`
     * 会补上中心化平移，保证与旧 ItemDisplay 版本的尺寸 / 位置逐像素一致。
     * 空芯灯也要建实体（方块灯的主实体就是它），只是建出来后立即被 [updateDisplayEntities] 隐藏。
     */
    protected fun spawnLightDisplay() {
        addEntity(
            ENTITY_LIGHT,
            BlockDisplayBuilder()
                .blockData(lightBlockData() ?: EMPTY_LIGHT_BLOCK_DATA)
                .transformation(createLightTransform())
                .build(getDisplayEntityLocation())
        )
        updateDisplayEntities()
    }

    override fun updateDisplayEntities() {
        // 空芯时灯芯视图换成 AIR：客户端没有可渲染的模型，等价于「看不见灯芯」。
        // 实体本身必须保留 —— 方块灯的 primaryEntityName 就是它，删掉会让每次回载都重建一次。
        getHeldEntity(BlockDisplay::class.java, ENTITY_LIGHT)?.block =
            lightBlockData() ?: EMPTY_LIGHT_BLOCK_DATA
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

        // 手持灯芯方块右键：换灯芯（优先于故障修复 / 潜行开关）。
        val heldCore = event.item?.type?.let { LampCore.fromMaterial(it) }
        if (heldCore != null) {
            handleCoreSwap(event, priority, heldCore)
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

        // 潜行右键：开关灯。无灯芯时没有可切换的灯芯外观，只提示一次，不改状态。
        if (event.player.isSneaking) {
            if (priority == EventPriority.NORMAL) {
                event.setUseItemInHand(Event.Result.DENY)
                return
            }
            if (lampCore.isEmpty) {
                event.player.sendActionBar(Component.translatable("rebarillumination.message.lamp.core_empty"))
                return
            }
            toggleLight(event.player)
            return
        }

        // 空芯灯没有灯芯可故障，燧石 / 荧石粉 / 空手修复这套交互整体跳过，交还原版逻辑。
        if (!lampCore.isEmpty) {
            handleFaultyModeInteraction(event, priority)
        }
    }

    /**
     * 切换开关状态。玩家交互传 [player] 以获得仅该玩家听到的音效；
     * 风弹等非玩家触发源传 null，改为在灯具位置向周围播放。
     *
     * 无灯芯时没有任何可切换的灯芯外观，直接忽略（玩家交互路径已在 [onInteractedWith] 提示）。
     */
    fun toggleLight(player: Player? = null) {
        if (lampCore.isEmpty) return
        val previousLit = isLit
        isLit = !isLit
        LampConfig.debugLog {
            "切换开关 ${key.asString()} @ ${block.location}：$previousLit -> $isLit（来源=${player?.name ?: "非玩家"}）"
        }
        updateDisplayEntities()

        val sound = if (previousLit) Sound.BLOCK_STONE_BUTTON_CLICK_OFF else Sound.BLOCK_STONE_BUTTON_CLICK_ON
        val location = getDisplayEntityLocation()
        if (player != null) {
            player.playSound(location, sound, toggleSoundVolume, toggleSoundPitch)
        } else {
            location.world.playSound(location, sound, toggleSoundVolume, toggleSoundPitch)
        }
    }

    /**
     * 手持灯芯方块右键：换灯芯。
     *
     * - 故障模式：拒绝交互，action bar 提示「故障中无法更换灯芯」；
     * - 目标芯 == 当前芯：拒绝交互（阻止把方块放到灯上），什么都不做（含 shift 右键）；
     * - 其余：扣手持 1 个（非创造）、返还旧芯（非创造）、刷新灯芯展示。
     *
     * NORMAL 阶段先 `DENY` 手持物品使用（否则会尝试放置方块），MONITOR 阶段才真正改状态，
     * 与开关灯 / 故障修复的既有约定一致，避免一次点击触发两次。
     */
    private fun handleCoreSwap(event: PlayerInteractEvent, priority: EventPriority, target: LampCore) {
        if (priority == EventPriority.NORMAL) {
            event.setUseItemInHand(Event.Result.DENY)
            return
        }

        val player = event.player
        // 同芯（含 shift 右键）：什么都不做。
        if (target == lampCore) return
        if (isFaulty) {
            player.sendActionBar(Component.translatable("rebarillumination.message.lamp.core_faulty"))
            return
        }

        swapCore(target, player)
    }

    /** 换芯主体：改字段 → 刷新展示 → 非创造扣手持 / 返还旧芯（空芯不返还）→ 音效。 */
    private fun swapCore(target: LampCore, player: Player) {
        val oldCore = lampCore
        LampConfig.debugLog { "玩家 ${player.name} 换灯芯 @ ${block.location}：$oldCore -> $target" }
        lampCore = target
        updateDisplayEntities()

        if (player.gameMode != org.bukkit.GameMode.CREATIVE) {
            val held = player.inventory.itemInMainHand
            if (held.amount <= 1) {
                player.inventory.setItemInMainHand(null)
            } else {
                held.amount -= 1
                player.inventory.setItemInMainHand(held)
            }

            // 旧芯按方块物品返还；无芯（EMPTY）没有材质，跳过。与原版水桶一致，放不下则掉在脚下。
            oldCore.recipeMaterial?.let { material ->
                val leftovers = player.inventory.addItem(ItemStack(material))
                leftovers.values.forEach { over -> player.world.dropItem(player.location, over) }
            }
        }

        player.playSound(
            getDisplayEntityLocation(),
            Sound.BLOCK_AMETHYST_BLOCK_CHIME,
            toggleSoundVolume,
            toggleSoundPitch
        )
    }

    // ---- 破坏 / 掉落 / tick ----
    override fun onPreBlockBreak(context: BlockBreakContext): Boolean {
        tryRemoveAllEntities()
        return true
    }

    override fun getDropItem(context: BlockBreakContext): ItemStack? {
        // Rebar 0.49 起本方法无条件调用，创造模式破坏 / 烧毁等 normallyDrops=false 的情况需自行拦截。
        if (!context.normallyDrops) return null
        // defaultItem 是白色模板，必须按当前颜色 / 灯芯现场重建，否则破坏后统一掉白色默认灯芯。
        LampVariants.variantStack(shape, lampColor, lampCore)?.let { return it }
        defaultItem?.let { return it.createNewItemStack() }
        // 正常情况不会走到这里：只有物品注册失败（如被其他插件按 key 覆盖）才会没有默认物品。
        RebarIlluminationAddon.instance.logger.warning(
            "方块 ${key.asString()} 未关联物品，破坏后掉落 ${fallbackDropMaterial}（请在启动日志中查找对应的注册错误）"
        )
        return ItemStack(fallbackDropMaterial)
    }

    override fun getPickItem(player: Player, includeData: Boolean): ItemStack? {
        // 创造 / 中键拾取同样要带颜色与灯芯，避免拿到不变的白色模板。
        return LampVariants.variantStack(shape, lampColor, lampCore) ?: super.getPickItem(player, includeData)
    }

    override fun tick() {
        // tick 仅对已加载区块生效，区块回载后自动恢复，无需额外重启逻辑。
        // 故障 tick 必须无条件调用：限时故障到期时要能自动清除，不能只在 isFaulty 时进入。
        tickFaultyMode()
        if (isRainbow) tickRainbow()
    }

    // ---- WAILA ----
    override fun getWaila(player: Player): WailaDisplay? {
        // 标题用「每色名称」（无芯带「外壳」后缀），与物品名 / lore 同一套叫法。
        val display = WailaDisplay.of(this, player, LampVariants.displayName(shape, lampColor, lampCore))
        val status = when {
            isFaulty -> Component.translatable("rebarillumination.message.lamp.faulty_mode")
            isLit -> Component.translatable("rebarillumination.message.lamp.state_on")
            else -> Component.translatable("rebarillumination.message.lamp.state_off")
        }
        display.add(status)
        // 灯芯行：只显示原版方块名，不加前缀（lore 里的「灯芯：」不影响 WAILA）。
        display.add(Component.translatable(lampCore.wailaTranslationKey))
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

        /** 故障态灯芯统一显示红石块。 */
        private val FAULT_BLOCK_DATA: BlockData = Material.REDSTONE_BLOCK.createBlockData()

        /**
         * 空芯灯的灯芯方块数据。
         *
         * `BlockDisplay` 的方块数据不允许为 null（Paper 侧 `setBlock` 要求 `@NotNull`），
         * 因此给 AIR：空气没有方块模型，客户端什么也画不出来，视觉上等同于「灯芯不存在」。
         */
        private val EMPTY_LIGHT_BLOCK_DATA: BlockData = Material.AIR.createBlockData()
    }
}
