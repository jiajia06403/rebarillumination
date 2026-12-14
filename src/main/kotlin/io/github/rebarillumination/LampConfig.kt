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
}
