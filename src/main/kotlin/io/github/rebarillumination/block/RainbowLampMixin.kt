package io.github.rebarillumination.block

import io.github.rebarillumination.LampConfig
import io.github.rebarillumination.util.LampColor
import org.bukkit.block.Block

/**
 * 彩虹灯行为。状态存放在 [RainbowState] 中（由实现方持有实例），本接口只负责行为。
 *
 * 重构前的实现为「每盏彩虹灯各自起一个协程，每 tick 轮询一次」，存在两个问题：
 *  1. 协程循环条件是 `world.isChunkLoaded(chunk)`，区块卸载即退出；
 *     而重启任务的调用只发生在 `postInitialise()`（新建方块时），
 *     `postLoad()`（区块回载复用方块）不会重启 → **回载后永久停色**。
 *  2. 每盏灯一个协程、每 tick 一次 `delayTicks(1)`，数量多时开销线性增长。
 *
 * 现在改为由基类的 [AbstractLampBlock.tick] 驱动（Rebar 的 tick 天然只对已加载方块生效，
 * 区块回载后自动恢复），不再持有协程与 Job。
 */
interface RainbowLamp {
    val block: Block

    var isRainbow: Boolean

    /** 彩虹变色状态（实现方提供实例）。 */
    val rainbow: RainbowState

    /** 上一 tick 展示的颜色序号（转发到 [rainbow]），-1 表示尚未展示。 */
    var lastRainbowColorIndex: Int
        get() = rainbow.lastColorIndex
        set(value) {
            rainbow.lastColorIndex = value
        }

    /** 将彩虹灯外观更新为指定颜色（各形状实现不同）。 */
    fun updateRainbowDisplay(color: LampColor)

    /**
     * 由基类 tick 调用：按世界 gameTime 计算当前应有的颜色，颜色变化时才刷新展示。
     * 调用线程即 tick 所在线程（主线程），无需额外调度。
     */
    fun tickRainbow() {
        if (!isRainbow) return

        val gameTime = block.world.gameTime
        val interval = LampConfig.rainbowColorChangeInterval
        val colorIndex = ((gameTime / interval) % RAINBOW_COLORS.size).toInt()
        if (colorIndex == rainbow.lastColorIndex) return

        rainbow.lastColorIndex = colorIndex
        updateRainbowDisplay(RAINBOW_COLORS[colorIndex])
    }

    companion object {
        /** Minecraft 16 种染色玻璃颜色，按光谱顺序循环。 */
        val RAINBOW_COLORS: List<LampColor> = listOf(
            LampColor.WHITE,
            LampColor.LIGHT_GRAY,
            LampColor.GRAY,
            LampColor.BLACK,
            LampColor.BROWN,
            LampColor.RED,
            LampColor.ORANGE,
            LampColor.YELLOW,
            LampColor.LIME,
            LampColor.GREEN,
            LampColor.CYAN,
            LampColor.LIGHT_BLUE,
            LampColor.BLUE,
            LampColor.PURPLE,
            LampColor.MAGENTA,
            LampColor.PINK
        )
    }
}
