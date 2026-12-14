package io.github.rebarillumination.guide

import io.github.pylonmc.rebar.content.guide.RebarGuide
import io.github.pylonmc.rebar.guide.pages.base.PagedGuidePage
import io.github.pylonmc.rebar.i18n.RebarArgument
import io.github.pylonmc.rebar.item.builder.ItemStackBuilder
import io.github.pylonmc.rebar.registry.RebarRegistry
import io.github.pylonmc.rebar.util.gui.GuiItems
import io.github.rebarillumination.LampKeys
import io.github.rebarillumination.LampShape
import io.github.rebarillumination.LampVariants
import io.github.rebarillumination.util.LampColor
import io.github.rebarillumination.util.LampCore
import net.kyori.adventure.text.Component
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import xyz.xenondevs.invui.gui.Gui
import xyz.xenondevs.invui.gui.Markers
import xyz.xenondevs.invui.gui.PagedGui
import xyz.xenondevs.invui.item.Item

/**
 * 某形状灯具的合成「配方说明页」，由指南里左键点击灯具变体打开。
 *
 * 为什么不直接用 Rebar 的 `ItemRecipesPage`：它靠 `RebarRecipe.isOutput(stack)`（内部是
 * `ItemStack.isSimilar`，比较完整组件含 PDC）匹配配方结果。而本插件的灯具颜色 / 灯芯全在 PDC 里，
 * 改色 / 洗白 / 换芯 / 取芯配方的注册结果又只是「白色 + 灯芯占位」，导致：
 *  - 非白色变体点开几乎没有配方；
 *  - 白色变体点开却混入改色 / 取芯等占位配方，结果图标还是白色方块灯，看不出原意。
 * 因此改为本页：每个配方一页仿合成台布局，原料 / 结果用**文字描述**代替具体变体，
 * 例如取芯原料写作「任一装有灯芯的球形灯」，不再依赖占位物品做精确匹配。
 *
 * 页面顺序：形状合成（每种图案一页）→ 换芯 / 装芯 → 改色 → 洗白 → 取芯。
 */
class LampRecipesPage(private val shape: LampShape) : PagedGuidePage {

    override fun getKey(): NamespacedKey = LampKeys.LAMP_RECIPES_GUIDE_PAGE

    override val title: Component
        get() = Component.translatable("rebarillumination.guide.page.lamp_recipes", RebarArgument.of("shape", shapeName))

    private val pages: List<Gui> by lazy {
        buildList {
            shape.illumarPatterns.forEach { pattern -> add(patternPage(pattern)) }
            add(recorePage())
            add(recolorPage())
            add(washPage())
            add(uncorePage())
        }
    }

    override fun getGui(player: Player): Gui {
        val gui = PagedGui.guisBuilder()
            .setStructure(
                "< b # # # # # s >",
                "x x x x x x x x x",
                "x x x x x x x x x",
                "x x x x x x x x x",
                "x x x x x x x x x",
                "x x x x x x x x x",
            )
            .addIngredient('#', GuiItems.background())
            .addIngredient('<', GuiItems.pagePrevious())
            .addIngredient('b', RebarGuide.backButton)
            .addIngredient('s', RebarGuide.searchItemsAndFluidsButton)
            .addIngredient('>', GuiItems.pageNext())
            .addIngredient('x', Markers.CONTENT_LIST_SLOT_HORIZONTAL)
            .addPageChangeHandler { _, newPage -> saveCurrentPage(player, newPage) }
        gui.setContent(pages)
        return gui.build().apply { loadCurrentPage(player, this) }
    }

    // ---- 各配方页 ----

    /** 形状合成：按 [LampShape.illumarPatterns] 摆出图案（彩色荧石粉版）。 */
    private fun patternPage(pattern: List<String>): Gui {
        val grid = mutableMapOf<Int, ItemStack>()
        pattern.forEachIndexed { row, line ->
            line.forEachIndexed { col, ch ->
                when (ch) {
                    'I' -> grid[row * 3 + col] = illumarDesc()
                    'N' -> grid[row * 3 + col] = nuggetDesc()
                    ' ' -> Unit
                    else -> error("$shape 图案出现未知字符 '$ch'：$pattern")
                }
            }
        }
        return recipeGui(grid, patternResult())
    }

    /** 装芯 / 换芯：任一 xx灯 + 任意灯芯方块 → 同色、该灯芯的 xx灯。 */
    private fun recorePage(): Gui = recipeGui(
        mapOf(0 to anyLamp(), 1 to anyCoreBlock()),
        described(
            lamp(LampColor.WHITE, LampCore.SEA_LANTERN),
            text("recore_result", shapeName),
            text("recore_result_lore")
        )
    )

    /** 改色：任一 xx灯 + 任意颜色的荧石粉 → 目标颜色的 xx灯。 */
    private fun recolorPage(): Gui = recipeGui(
        mapOf(0 to anyLamp(), 1 to recolorDust()),
        described(
            lamp(LampColor.WHITE, LampCore.SEA_LANTERN),
            text("recolor_result", shapeName),
            text("recolor_result_lore")
        )
    )

    /** 洗白：任一有色 xx灯 + 水桶 → 无色 xx灯。 */
    private fun washPage(): Gui = recipeGui(
        mapOf(0 to anyColoredLamp(), 1 to waterBucket()),
        described(
            lamp(LampColor.COLORLESS, LampCore.SEA_LANTERN),
            text("wash_result", shapeName),
            text("wash_result_lore")
        )
    )

    /** 取芯：任一装有灯芯的 xx灯 单独放入合成格 → 同色 xx灯外壳 + 返还灯芯。 */
    private fun uncorePage(): Gui = recipeGui(
        mapOf(
            0 to described(
                lamp(LampColor.RAINBOW, LampCore.DEFAULT),
                text("any_cored_lamp", shapeName),
                text("any_cored_lamp_lore"),
                text("uncore_input_lore")
            )
        ),
        described(
            lamp(LampColor.WHITE, LampCore.EMPTY),
            text("uncore_result", shapeName),
            text("uncore_result_lore")
        )
    )

    // ---- 图标 / 描述物品 ----

    private fun illumarDesc(): ItemStack {
        val whiteIllumar = RebarRegistry.ITEMS[LampKeys.illumarKey(LampColor.WHITE)]
            ?.createNewItemStack() ?: ItemStack.of(Material.GLOWSTONE_DUST)
        return described(whiteIllumar, text("illumar"), text("illumar_lore"))
    }

    private fun nuggetDesc(): ItemStack =
        described(ItemStack.of(Material.IRON_NUGGET), text("nugget"), text("nugget_lore"))

    private fun anyLamp(): ItemStack = described(
        lamp(LampColor.RAINBOW, LampCore.DEFAULT),
        text("any_lamp", shapeName),
        text("any_lamp_lore")
    )

    private fun anyColoredLamp(): ItemStack = described(
        lamp(LampColor.RAINBOW, LampCore.DEFAULT),
        text("any_colored_lamp", shapeName),
        text("any_colored_lamp_lore")
    )

    private fun anyCoreBlock(): ItemStack = described(
        ItemStack.of(Material.SEA_LANTERN),
        text("any_core_block"),
        text("any_core_block_lore")
    )

    private fun recolorDust(): ItemStack {
        val whiteIllumar = RebarRegistry.ITEMS[LampKeys.illumarKey(LampColor.WHITE)]
            ?.createNewItemStack() ?: ItemStack.of(Material.GLOWSTONE_DUST)
        return described(whiteIllumar, text("recolor_dust"), text("recolor_dust_lore"))
    }

    private fun waterBucket(): ItemStack = described(
        ItemStack.of(Material.WATER_BUCKET),
        text("water_bucket"),
        text("water_bucket_lore")
    )

    private fun patternResult(): ItemStack = described(
        lamp(LampColor.WHITE, LampCore.EMPTY),
        text("shape_result", shapeName),
        text("shape_result_lore")
    )

    // ---- 通用工具 ----

    private val shapeName: Component
        get() = Component.translatable("rebarillumination.item.${LampKeys.mergedLampKey(shape).key}.name")

    private fun lamp(color: LampColor, core: LampCore): ItemStack =
        requireNotNull(LampVariants.variantStack(shape, color, core)) {
            "灯具物品未注册：${shape.blockKeyPrefix}"
        }

    /** 保留 [base] 的外观与组件，只替换名称与 lore 为说明文字。 */
    private fun described(base: ItemStack, name: Component, vararg lore: Component): ItemStack =
        ItemStackBuilder.copyOf(base)
            .name(name)
            .clearLore()
            .lore(lore.toList())
            .build()

    private fun text(key: String): Component =
        Component.translatable("rebarillumination.guide.recipe.$key")

    private fun text(key: String, arg: Component): Component =
        Component.translatable("rebarillumination.guide.recipe.$key", RebarArgument.of("shape", arg))

    /**
     * 仿 Rebar 配方预览的 5×9 布局：左侧合成台图标、中间 3×3 输入格、右侧结果槽。
     *
     * @param grid 输入格索引（0–8，按行优先）→ 展示物品
     */
    private fun recipeGui(grid: Map<Int, ItemStack>, result: ItemStack): Gui {
        val gui = Gui.builder()
            .setStructure(
                "# # # # # # # # #",
                "# # # 0 1 2 # # #",
                "# b # 3 4 5 # r #",
                "# # # 6 7 8 # # #",
                "# # # # # # # # #",
            )
            .addIngredient('#', GuiItems.backgroundBlack())
            .addIngredient('b', Item.simple(ItemStack.of(Material.CRAFTING_TABLE)))
            .addIngredient('r', Item.simple(result))
            .build()
        grid.forEach { (index, stack) ->
            gui.setItem(12 + index % 3 + 9 * (index / 3), Item.simple(stack))
        }
        return gui
    }
}
