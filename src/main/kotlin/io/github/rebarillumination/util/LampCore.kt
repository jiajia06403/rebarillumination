package io.github.rebarillumination.util

import io.github.rebarillumination.LampConfig
import io.github.rebarillumination.RebarIlluminationAddon
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.block.data.BlockData
import org.bukkit.block.data.Lightable

/**
 * 灯具「灯芯」可选方块。
 *
 * 灯芯通过物品 PDC（[io.github.rebarillumination.LampKeys.LAMP_CORE]）指定，与颜色同款机制：
 * 同一形状的物品 key 不变，灯芯只影响灯芯展示实体所用的方块与 lore 文案。
 *
 * 特有状态 [EMPTY]（无灯芯）：新合成的灯默认如此，放入任意灯芯方块即为该灯芯，
 * 把灯单独放进合成格可把灯芯取回。
 *
 * 可装灯芯的列表来源（共 23 项）：
 *  - 用户指定 9 项：海晶灯、萤石、南瓜灯、蛙鸣灯 ×3、红石块、青金石块、绿宝石块；
 *  - 用户批准的候选 7 类：菌光体、铜灯、红石灯、哭泣的黑曜石、岩浆块、紫水晶块、幽匿块；
 *    其中铜灯按用户要求展开为**全部 8 种锈蚀态（含打蜡）**。
 *
 * 明暗表达：
 *  - 灯芯实体是 `BlockDisplay`，可以直接带方块状态，所以红石灯 / 铜灯的熄灭态就是
 *    「同一方块 + `lit=false`」（[stateful]），外观与原版熄灭态完全一致；
 *  - 其余灯芯没有原版熄灭形态，取同色系哑光方块 / 原版配对方块 / 用户指定方块（见各枚举注释）；
 *  - 熄灭态可由配置文件 `decoration_lamp.yml` 的 `core-unlit-block-data` 逐项覆写
 *    （键为 Minecraft 物品 / 方块 ID，值为 BlockData 字符串）；整个配置节不存在时回退到上述硬编码映射。
 *
 * 故障态不由灯芯决定，统一显示红石块（见 `AbstractLampBlock.lightBlockData`）。
 */
enum class LampCore(
    /** 点亮时灯芯显示的方块；[EMPTY]（无灯芯）没有材质，为 null。 */
    val litMaterial: Material?,
    /** 关灯时灯芯显示的方块；[EMPTY] 为 null。 */
    val unlitMaterial: Material?,
    /** true 表示明暗由方块状态 `lit` 表达（同一材质），而不是换材质。 */
    private val stateful: Boolean = false
) {
    /**
     * 无灯芯：新合成灯具的默认状态。
     *
     * 没有方块材质（灯芯展示实体因此隐藏），也不是任何配方的原料；
     * 装芯 = 换芯配方 / 手持灯芯方块右键，取芯 = 把灯单独放进合成格。
     */
    EMPTY(null, null),

    // ---- 用户指定的 9 项 ----

    /** 海晶灯（默认灯芯，与旧版本行为一致）。 */
    SEA_LANTERN(Material.SEA_LANTERN, Material.NETHERITE_BLOCK),

    /** 萤石；熄灭态取同色系哑光方块陶瓦。 */
    GLOWSTONE(Material.GLOWSTONE, Material.TERRACOTTA),

    /** 南瓜灯；熄灭态即原版雕刻南瓜（同一模型，去掉火光）。 */
    JACK_O_LANTERN(Material.JACK_O_LANTERN, Material.CARVED_PUMPKIN),

    /** 赭黄蛙鸣灯；熄灭态取同色系蜂巢块。 */
    OCHRE_FROGLIGHT(Material.OCHRE_FROGLIGHT, Material.HONEYCOMB_BLOCK),

    /** 珠光蛙鸣灯；熄灭态取同色系方解石。 */
    PEARLESCENT_FROGLIGHT(Material.PEARLESCENT_FROGLIGHT, Material.CALCITE),

    /** 青翠蛙鸣灯；熄灭态取同色系苔藓块。 */
    VERDANT_FROGLIGHT(Material.VERDANT_FROGLIGHT, Material.MOSS_BLOCK),

    /** 红石块；熄灭态取暗红哑光的下界疣块。 */
    REDSTONE_BLOCK(Material.REDSTONE_BLOCK, Material.NETHER_WART_BLOCK),

    /** 青金石块；熄灭态取同色系哑光方块蓝色陶瓦。 */
    LAPIS_BLOCK(Material.LAPIS_BLOCK, Material.BLUE_TERRACOTTA),

    /** 绿宝石块；熄灭态取同色系哑光方块绿色陶瓦。 */
    EMERALD_BLOCK(Material.EMERALD_BLOCK, Material.GREEN_TERRACOTTA),

    // ---- 用户批准的候选（铜灯展开为 8 种锈蚀态）----

    /** 菌光体；熄灭态用棕色蘑菇方块（同为棕黄颗粒质感）。 */
    SHROOMLIGHT(Material.SHROOMLIGHT, Material.BROWN_MUSHROOM_BLOCK),

    /** 铜灯（未锈蚀）。 */
    COPPER_BULB(Material.COPPER_BULB, Material.COPPER_BULB, stateful = true),
    /** 斑驳的铜灯。 */
    EXPOSED_COPPER_BULB(Material.EXPOSED_COPPER_BULB, Material.EXPOSED_COPPER_BULB, stateful = true),
    /** 风化的铜灯。 */
    WEATHERED_COPPER_BULB(Material.WEATHERED_COPPER_BULB, Material.WEATHERED_COPPER_BULB, stateful = true),
    /** 氧化的铜灯。 */
    OXIDIZED_COPPER_BULB(Material.OXIDIZED_COPPER_BULB, Material.OXIDIZED_COPPER_BULB, stateful = true),
    /** 打蜡的铜灯。 */
    WAXED_COPPER_BULB(Material.WAXED_COPPER_BULB, Material.WAXED_COPPER_BULB, stateful = true),
    /** 打蜡的斑驳铜灯。 */
    WAXED_EXPOSED_COPPER_BULB(
        Material.WAXED_EXPOSED_COPPER_BULB, Material.WAXED_EXPOSED_COPPER_BULB, stateful = true
    ),
    /** 打蜡的风化铜灯。 */
    WAXED_WEATHERED_COPPER_BULB(
        Material.WAXED_WEATHERED_COPPER_BULB, Material.WAXED_WEATHERED_COPPER_BULB, stateful = true
    ),
    /** 打蜡的氧化铜灯。 */
    WAXED_OXIDIZED_COPPER_BULB(
        Material.WAXED_OXIDIZED_COPPER_BULB, Material.WAXED_OXIDIZED_COPPER_BULB, stateful = true
    ),

    /** 红石灯（点亮态）；熄灭态是同方块的 `lit=false`。 */
    REDSTONE_LAMP(Material.REDSTONE_LAMP, Material.REDSTONE_LAMP, stateful = true),

    /** 哭泣的黑曜石；熄灭态用普通黑曜石。 */
    CRYING_OBSIDIAN(Material.CRYING_OBSIDIAN, Material.OBSIDIAN),

    /** 岩浆块；熄灭态用下界岩。 */
    MAGMA_BLOCK(Material.MAGMA_BLOCK, Material.NETHERRACK),

    /** 紫水晶块；熄灭态用遮光玻璃。 */
    AMETHYST_BLOCK(Material.AMETHYST_BLOCK, Material.TINTED_GLASS),

    /** 幽匿块；熄灭态用煤炭块。 */
    SCULK(Material.SCULK, Material.COAL_BLOCK);

    /** 灯芯方块的翻译键（如 `block.minecraft.sea_lantern`），lore 中按玩家语言渲染；[EMPTY] 用自定义键。 */
    val translationKey: String
        get() = litMaterial?.translationKey() ?: EMPTY_TRANSLATION_KEY

    /**
     * WAILA 里显示的灯芯名键。
     *
     * WAILA 那行没有「灯芯：」前缀，空芯时沿用 lore 的「无」会看不出在说什么，
     * 故单独回退到「无灯芯」；有芯时与 [translationKey] 相同。
     */
    val wailaTranslationKey: String
        get() = if (isEmpty) EMPTY_WAILA_TRANSLATION_KEY else translationKey

    /** 是否是无灯芯（无方块材质、无换芯原料、无展示方块）。 */
    val isEmpty: Boolean
        get() = this == EMPTY

    /** 换灯芯配方所需的原料方块（点亮态材质，与原版物品一一对应）；[EMPTY] 无原料，返回 null。 */
    val recipeMaterial: Material?
        get() = litMaterial

    /** 点亮态方块数据：`stateful` 灯芯额外带上 `lit=true`（红石灯 / 铜灯的发光贴图）；[EMPTY] 返回 null。 */
    val litBlockData: BlockData?
        get() = litMaterial?.let { buildBlockData(it, if (stateful) true else null) }

    /**
     * 熄灭态方块数据：
     *  - 配置节存在时严格取 [UNLIT_OVERRIDES]（未列出 / 解析失败返回 null，熄灭时灯芯不可见）；
     *  - 配置节不存在时回退内置映射：`stateful` 灯芯同材质 `lit=false`，其余用 [unlitMaterial]。
     * [EMPTY] 返回 null。
     */
    val unlitBlockData: BlockData?
        get() {
            UNLIT_OVERRIDES?.let { return it[this] }
            return unlitMaterial?.let { buildBlockData(it, if (stateful) false else null) }
        }

    companion object {
        /**
         * 缺数据时的回退灯芯 = 海晶灯（旧版本灯具的行为）。
         *
         * 只用于「老物品 / 老方块上没有灯芯 PDC」的回退，**不能**当作新合成产物的默认值，
         * 新产物请用 [CRAFT_DEFAULT]。
         */
        val DEFAULT: LampCore = SEA_LANTERN

        /** 新合成灯具的默认灯芯：无灯芯，由玩家自行装芯。 */
        val CRAFT_DEFAULT: LampCore = EMPTY

        /** [EMPTY] 的翻译键（对应 `lang/<locale>.yml` 的 `core.empty`）。 */
        private const val EMPTY_TRANSLATION_KEY = "rebarillumination.core.empty"

        /** [EMPTY] 在 WAILA 里的翻译键（`core.empty_waila`，无前缀时说得完整些）。 */
        private const val EMPTY_WAILA_TRANSLATION_KEY = "rebarillumination.core.empty_waila"

        /** 按枚举名查找（忽略大小写），找不到返回 null（不打印告警）。 */
        fun fromNameOrNull(name: String): LampCore? =
            entries.find { it.name.equals(name, ignoreCase = true) }

        /**
         * 按「手持方块材质」反查灯芯（手持右键换芯用）。
         *
         * 23 个可装灯芯的 [litMaterial] 互不相同（铜灯各锈蚀 / 打蜡态本身就是不同 `Material`），
         * 故可精确反查；只认亮态材质，熄灭态（如陶瓦、下界岩）不作为换芯原料。
         * [EMPTY] 没有材质，不进表（`mapNotNull` 而非 `associateBy`）。
         */
        private val BY_LIT_MATERIAL: Map<Material, LampCore> by lazy {
            entries.mapNotNull { core -> core.litMaterial?.let { it to core } }.toMap()
        }

        fun fromMaterial(material: Material): LampCore? = BY_LIT_MATERIAL[material]

        /**
         * 配置覆写的熄灭态方块数据（`core-unlit-block-data`，键为物品 / 方块 ID 或枚举名）。
         *
         * null 表示整个配置节不存在 → 走枚举内置硬编码映射；
         * 非 null 表示配置节存在（即使空表）→ 只有表中有效条目有熄灭态，
         * 删除条目 / 未知灯芯 / 非法 BlockData 告警后跳过（对应灯芯熄灭时不可见）。
         */
        private val UNLIT_OVERRIDES: Map<LampCore, BlockData>? by lazy {
            val configured = LampConfig.coreUnlitBlockData ?: return@lazy null
            buildMap {
                for ((coreKey, raw) in configured) {
                    val core = resolveCoreKey(coreKey)
                    if (core == null) {
                        logWarning("未知的灯芯 ID '$coreKey'（decoration_lamp.yml -> core-unlit-block-data），已忽略")
                        continue
                    }
                    if (core.isEmpty) continue
                    try {
                        put(core, Bukkit.createBlockData(raw))
                    } catch (e: Exception) {
                        logWarning(
                            "灯芯 $coreKey 的熄灭态方块数据 '$raw' 无效，已忽略: ${e.message}"
                        )
                    }
                }
            }
        }

        /** 配置键解析：优先 Minecraft 物品 / 方块 ID（如 `minecraft:sea_lantern`），兼容 `LampCore` 枚举名。 */
        private fun resolveCoreKey(key: String): LampCore? {
            val material = runCatching { Material.matchMaterial(key) }.getOrNull()
            if (material != null) fromMaterial(material)?.let { return it }
            return fromNameOrNull(key)
        }

        /** 配置解析告警；极端情况下（插件尚未初始化）也不因日志本身抛异常。 */
        private fun logWarning(message: String) {
            runCatching { RebarIlluminationAddon.instance.logger.warning(message) }
        }

        /**
         * 生成方块数据；[lit] 为 null 时不改状态，否则给所有可点亮的方块设置 `lit`。
         *
         * 红石灯与铜灯都实现 `Lightable`，这一个分支即可覆盖；铜灯的 `powered` 只影响红石逻辑，
         * 不影响贴图的发光，故不改。
         */
        private fun buildBlockData(material: Material, lit: Boolean?): BlockData {
            val data = material.createBlockData()
            if (lit != null && data is Lightable) {
                data.isLit = lit
            }
            return data
        }
    }
}
