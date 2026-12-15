package io.github.rebarillumination.block

/**
 * 灯具的可变状态对象。
 *
 * 重构前，[FaultyLamp] / [RainbowLamp] 两个接口把 `isFaulty` / `faultyEndTick` /
 * `lastRainbowColorIndex` 等状态字段强压在 [AbstractLampBlock] 上（接口声明 + 基类实现），
 * 导致：
 *  - 基类成了一个「什么都装」的巨型状态容器，子类无法只取其一；
 *  - 状态与行为混在同一个类里，逻辑无法脱离 Bukkit 单测。
 *
 * 现在状态被抽成纯数据对象，由基类持有实例并委托读写（[FaultyLamp.fault] /
 * [RainbowLamp.rainbow]），行为仍留在接口的默认方法中。状态本身不依赖 Bukkit，可直接单测。
 */

/** 故障模式状态。 */
class FaultState {
    /** 是否处于故障模式（燧石敲出手动故障，或旧版本遗留的限时故障）。 */
    var active: Boolean = false

    /** 限时故障的结束时刻（世界 gameTime）；0 表示手动故障，不会自行恢复。 */
    var endTick: Long = 0L

    /** 是否是尚未到期的限时故障（手动敲出的故障没有结束时刻，不会自行恢复）。 */
    val isFaulting: Boolean
        get() = active && endTick > 0

    /** 从持久化数据恢复；非故障态不应携带结束时刻（旧版本可能遗留），归一化为 0。 */
    fun load(active: Boolean, endTick: Long) {
        this.active = active
        this.endTick = if (active) endTick else 0L
    }

    /** 清除故障（含结束时刻）。 */
    fun clear() {
        active = false
        endTick = 0L
    }
}

/** 彩虹变色状态。 */
class RainbowState {
    /** 上一 tick 展示的颜色序号；-1 表示尚未展示（下次 tick 必定刷新）。 */
    var lastColorIndex: Int = -1
}
