package io.github.rebarillumination

import io.github.pylonmc.rebar.addon.RebarAddon
import org.bukkit.Material
import org.bukkit.plugin.java.JavaPlugin
import java.util.*

/**
 * 插件入口。
 *
 * 说明：原先这里持有一个绑定插件生命周期的 `CoroutineScope`，供彩虹灯变色协程使用。
 * 彩虹灯改为 tick 驱动后已无任何协程调用（`kotlinx-coroutines-core` 依赖也已移除），
 * scope 随之删除；将来若确实需要异步逻辑，再按插件生命周期重建即可。
 */
class RebarIlluminationAddon : JavaPlugin(), RebarAddon {

    companion object {
        lateinit var instance: RebarIlluminationAddon
            private set
    }

    override val javaPlugin: JavaPlugin
        get() = this

    override val defaultLanguage: Locale
        get() = Locale.ENGLISH

    override val material: Material
        get() = Material.REDSTONE_LAMP

    override fun onEnable() {
        instance = this
        registerWithRebar()
        server.pluginManager.registerEvents(LampProjectileListener, this)
        server.pluginManager.registerEvents(LampRecipeListener, this)
        server.pluginManager.registerEvents(LampMigration, this)

        RebarIlluminationItems.initialize()
        RebarIlluminationBlocks.initialize()
        RebarIlluminationRecipes.initialize()
        RebarIlluminationResearch.initialize()
        RebarIlluminationGuide.initialize()
        LampConfig.debugLog { "调试模式已启用（decoration_lamp.yml -> debug: true）" }
    }
}
