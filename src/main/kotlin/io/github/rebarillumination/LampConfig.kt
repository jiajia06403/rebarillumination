package io.github.rebarillumination

import io.github.pylonmc.rebar.config.ConfigSection
import io.github.pylonmc.rebar.config.adapter.ConfigAdapter

/**
 * 插件配置的唯一入口。
 *
 * 重构前 `decoration_lamp` 配置节在 [io.github.rebarillumination.block.FaultyLamp]
 * 与 [io.github.rebarillumination.block.RainbowLamp] 中各定义一次，配置项散落在多个
 * `by lazy` 中且无说明。此处集中管理并补注释。
 *
 * 注意：所有配置项均为进程内缓存（首次访问时读取），`/reload` 或重启后才会重新读取。
 */
object LampConfig {

    private fun section(): ConfigSection = ConfigSection.fromSettings(LampKeys.CONFIG_KEY)

    /**
     * 调试模式开关（decoration_lamp.yml -> `debug`）。默认 false。
     *
     * Rebar 自身没有全局调试日志开关（仅提供 `/rb debug` 调试物品），故由本插件自行控制。
     * 开启后 [debugLog] 才会输出 `[DEBUG]` 前缀日志；关闭时热路径只做一次布尔判断，
     * 不构造消息字符串。
     */
    val debug: Boolean by lazy {
        runCatching { section().get("debug", ConfigAdapter.BOOLEAN, false) }.getOrDefault(false)
    }

    /** 仅在 [debug] 开启时输出调试日志。 */
    inline fun debugLog(message: () -> String) {
        if (!debug) return
        runCatching { RebarIlluminationAddon.instance.logger.info("[DEBUG] ${message()}") }
    }

    /** 故障检测的 tick 间隔（同时作为灯方块的统一 tick 间隔）。越小越灵敏、开销越大。默认 2。 */
    val lampFaultTickInterval: Int by lazy {
        section().get("lamp-fault-tick-interval", ConfigAdapter.INTEGER, 2).coerceAtLeast(1)
    }

    /** 每次故障检测触发随机故障的概率（0–1）。默认 0.02。 */
    val faultChance: Double by lazy {
        section().get("fault-chance", ConfigAdapter.DOUBLE, 0.02).coerceIn(0.0, 1.0)
    }

    /** 随机故障的最短持续时间，单位为「检测次数」（乘以 [lampFaultTickInterval] 得 tick 数）。默认 1。 */
    val minFaultDuration: Int by lazy {
        section().get("min-fault-duration", ConfigAdapter.INTEGER, 1).coerceAtLeast(1)
    }

    /** 随机故障的最长持续时间，单位同上。默认 20。 */
    val maxFaultDuration: Int by lazy {
        section().get("max-fault-duration", ConfigAdapter.INTEGER, 20).coerceAtLeast(minFaultDuration)
    }

    /** 故障状态下空手右键一次性修好的概率（0–1）。默认 0.05。 */
    val rightClickFixChance: Double by lazy {
        section().get("right-click-fix-chance", ConfigAdapter.DOUBLE, 0.05).coerceIn(0.0, 1.0)
    }

    /** 彩虹灯换色间隔（tick）。默认 10。 */
    val rainbowColorChangeInterval: Int by lazy {
        section().get("rainbow-color-change-interval", ConfigAdapter.INTEGER, 10).coerceAtLeast(1)
    }

    /** 风弹（含旋风人风弹）命中灯具时是否切换开关。默认 true。 */
    val windChargeToggle: Boolean by lazy {
        section().get("wind-charge-toggle", ConfigAdapter.BOOLEAN, true)
    }

    /**
     * 灯芯熄灭态映射（`core-unlit-block-data` 子节）。
     *
     * 键为灯芯对应的 Minecraft 物品 / 方块 ID（如 `minecraft:sea_lantern`，也兼容
     * [io.github.rebarillumination.util.LampCore] 枚举名），值为 Bukkit BlockData 字符串
     * （可带方块状态，如 `minecraft:redstone_lamp[lit=false]`）。
     *
     * 返回 null 表示整个子节不存在或配置文件无法读取，调用方使用内置硬编码映射；
     * 返回非 null（含空表）表示子节存在，只有表中列出的灯芯拥有熄灭态，
     * 删除条目 / 条目非法不再回退内置值。
     */
    val coreUnlitBlockData: Map<String, String>? by lazy {
        val config = try {
            section()
        } catch (e: Exception) {
            logWarning("读取配置 decoration_lamp.yml 失败，将使用内置灯芯熄灭态映射: ${e.message}")
            return@lazy null
        }
        if (!runCatching { config.has("core-unlit-block-data") }.getOrDefault(false)) {
            return@lazy null
        }
        try {
            config.get(
                "core-unlit-block-data",
                ConfigAdapter.MAP.from(ConfigAdapter.STRING, ConfigAdapter.STRING),
                emptyMap()
            )
        } catch (e: Exception) {
            logWarning(
                "读取配置 decoration_lamp.yml 的 core-unlit-block-data 失败，按空映射处理（熄灭时不显示灯芯）: ${e.message}"
            )
            emptyMap()
        }
    }

    private fun logWarning(message: String) {
        runCatching { RebarIlluminationAddon.instance.logger.warning(message) }
    }
}
