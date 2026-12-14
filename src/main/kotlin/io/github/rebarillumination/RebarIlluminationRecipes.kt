package io.github.rebarillumination

import io.github.pylonmc.rebar.item.ItemTypeWrapper
import io.github.pylonmc.rebar.item.RebarItemSchema
import io.github.pylonmc.rebar.recipe.ingredient.FluidOrItem
import io.github.pylonmc.rebar.recipe.ingredient.ItemChoice
import io.github.pylonmc.rebar.recipe.vanilla.ShapedRecipeType
import io.github.pylonmc.rebar.recipe.vanilla.ShapelessRecipeType
import io.github.pylonmc.rebar.recipe.vanilla.ShapedRebarRecipe
import io.github.pylonmc.rebar.recipe.vanilla.ShapelessRebarRecipe
import io.github.pylonmc.rebar.registry.RebarRegistry
import io.github.rebarillumination.util.LampColor
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.RecipeChoice
import org.bukkit.inventory.ShapedRecipe
import org.bukkit.inventory.ShapelessRecipe
import org.bukkit.inventory.recipe.CraftingBookCategory

object RebarIlluminationRecipes {

    /** 改色目标色 = 除无色外的全部颜色（16 标准色 + 彩虹），同时决定所需荧石粉的颜色。 */
    private val RECOLOR_TARGETS = LampColor.entries.filter { it != LampColor.COLORLESS }

    /** 改色原料 = 全部 18 种灯物品（含彩虹与无色），使用时按目标色排除同色。 */
    private val RECOLOR_SOURCES = LampColor.entries

    /** 可被水桶洗白的灯 = 16 标准色 + 彩虹（无色灯本身已是无色）。 */
    private val WASHABLE_SOURCES = RECOLOR_TARGETS

    /** 已注册的灯形状配方条数，仅用于启动日志自检（应为 Σ 形状图案数 × 颜色数 = 108）。 */
    private var registeredShapeRecipes = 0

    fun initialize() {
        // 注册荧石粉配方（不含彩虹；无色没有荧石粉）。
        LampColor.entries.filter { it.hasIllumar && it != LampColor.RAINBOW }.forEach { color ->
            registerIllumarRecipe(color)
        }

        registerRainbowIllumarRecipe()

        // 注册所有形状的灯配方（图案数据在 LampShape 中，一路生成，无重复代码）。
        LampShape.entries.forEach { shape ->
            LampColor.entries.forEach { color -> registerShapeRecipes(shape, color) }
        }

        // 改色：灯 + 荧石粉 → 新颜色的同类灯（排除同色；彩虹灯也可直接染成单色）。
        registerRecolorRecipes()

        // 洗白：有色灯 + 水桶 → 无色灯（空桶由原版 craftRemainder 自动返还）。
        registerWashRecipes()

        RebarIlluminationAddon.instance.logger.info("已注册 $registeredShapeRecipes 条灯具合成配方")
    }

    private fun registerIllumarRecipe(color: LampColor) {
        val illumarKey = LampKeys.illumarKey(color)
        val schema = RebarRegistry.ITEMS[illumarKey] ?: return
        val illumarItem = schema.createNewItemStack()
        illumarItem.amount = 8

        val recipe = ShapedRecipe(illumarKey, illumarItem)
            .shape("GGG", "GDG", "GGG")
            .setIngredient('G', Material.GLOWSTONE_DUST)
            .setIngredient('D', color.dyeMaterial)

        ShapedRecipeType.addRecipe(ShapedRebarRecipe.fromVanilla(recipe))
    }

    private fun registerRainbowIllumarRecipe() {
        val rainbowIllumarKey = LampKeys.illumarKey(LampColor.RAINBOW)
        val schema = RebarRegistry.ITEMS[rainbowIllumarKey] ?: return
        val rainbowIllumarItem = schema.createNewItemStack()
        rainbowIllumarItem.amount = 4

        // 红橙黄绿青蓝紫 7 种颜色。
        val rainbowColors = listOf(
            LampColor.RED,
            LampColor.ORANGE,
            LampColor.YELLOW,
            LampColor.GREEN,
            LampColor.CYAN,
            LampColor.BLUE,
            LampColor.PURPLE
        )

        // 获取这 7 种颜色的荧石粉物品。
        val illumarItems = rainbowColors.mapNotNull { color ->
            RebarRegistry.ITEMS[LampKeys.illumarKey(color)]?.createNewItemStack()
        }

        if (illumarItems.size < 7) return

        // 无序合成配方。
        val recipe = ShapelessRecipe(rainbowIllumarKey, rainbowIllumarItem)
        illumarItems.forEach { recipe.addIngredient(it) }

        ShapelessRecipeType.addRecipe(ShapelessRebarRecipe.fromVanilla(recipe))
    }

    /** 金属粒原料选择器：铁粒 / 金粒 / 铜粒任一。 */
    private val NUGGETS = RecipeChoice.MaterialChoice(
        Material.IRON_NUGGET, Material.GOLD_NUGGET, Material.COPPER_NUGGET
    )

    /**
     * 按 [LampShape] 中登记的图案，为「某形状 + 某颜色」注册全部合成配方。
     *
     * 重构前这里是 5 个结构雷同的函数（共约 140 行），差异仅在图案字符串与 key；
     * 现在图案数据化进 [LampShape]，本函数只负责「取图案 → 填原料 → 注册」。
     *  - 有荧石粉的颜色：`I` = 该色荧石粉（精确匹配 Rebar 物品）
     *  - 无色（无荧石粉）：`G` = 萤石粉
     *  - `N` = 任意金属粒
     */
    private fun registerShapeRecipes(shape: LampShape, color: LampColor) {
        val result = lampResultOf(shape, color) ?: return

        val illumar = if (color.hasIllumar) illumarItemOf(color) ?: return else null
        val patterns = if (color.hasIllumar) shape.illumarPatterns else shape.glowstonePatterns
        val catalystChar = if (color.hasIllumar) 'I' else 'G'
        val catalystChoice = if (illumar != null) RecipeChoice.exactChoice(illumar)
        else RecipeChoice.MaterialChoice(Material.GLOWSTONE_DUST)

        patterns.forEachIndexed { index, pattern ->
            val recipe = ShapedRecipe(shape.recipeKey(color, index), result.clone())
                .shape(*pattern.toTypedArray())
                .setIngredient(catalystChar, catalystChoice)
                .setIngredient('N', NUGGETS)
            ShapedRecipeType.addRecipe(ShapedRebarRecipe.fromVanilla(recipe))
            registeredShapeRecipes++
        }
    }

    /**
     * 某形状某颜色的「产物物品」。
     *
     * 合并形状没有 `sphere_lamp_<color>` 物品 key（只有 `sphere_lamp`），故走 [LampVariants.coloredStack]
     * 现场构造带色 stack；其余形状沿用 schema 模板。
     */
    private fun lampResultOf(shape: LampShape, color: LampColor): ItemStack? =
        if (LampVariants.isMerged(shape)) LampVariants.coloredStack(shape, color)
        else RebarRegistry.ITEMS[shape.blockKey(color)]?.createNewItemStack()

    /**
     * 某形状若干颜色灯的「原料选择器」。
     *
     * 合并形状用 [LampVariants.choiceForColors] 按组件精确区分颜色；其余形状仍按 schema 模糊匹配
     * （不比较组件，见 [choiceOf]）。
     */
    private fun lampSourceChoiceOf(shape: LampShape, colors: Collection<LampColor>): ItemChoice? =
        if (LampVariants.isMerged(shape)) {
            LampVariants.choiceForColors(shape, colors)
        } else {
            val schemas = colors.mapNotNull { RebarRegistry.ITEMS[shape.blockKey(it)] }
            if (schemas.size == colors.size) choiceOf(*schemas.toTypedArray()) else null
        }

    /** 取得某颜色荧石粉的物品副本（无荧石粉时返回 null）。 */
    private fun illumarItemOf(color: LampColor): ItemStack? {
        return RebarRegistry.ITEMS[LampKeys.illumarKey(color)]?.createNewItemStack()
    }

    /** 按 Rebar 物品 schema 匹配的原料选择器（不比较组件，避免实例级差异导致失配）。 */
    private fun choiceOf(vararg schemas: RebarItemSchema): ItemChoice =
        ItemChoice.builder().apply {
            schemas.forEach { addFuzzy(ItemTypeWrapper(it)) }
        }.build()

    /** 按原版材质匹配的原料选择器（排除 Rebar 同名物品）。 */
    private fun vanillaChoice(material: Material): ItemChoice =
        ItemChoice.builder().addFuzzy(ItemTypeWrapper(material)).build()

    /** 注册一条无序 Rebar 配方，原料用 [ItemChoice] 直接描述。 */
    private fun registerShapeless(key: NamespacedKey, result: ItemStack, ingredients: List<ItemChoice>) {
        ShapelessRecipeType.addRecipe(
            ShapelessRebarRecipe(
                ingredients,
                FluidOrItem.Item(result),
                CraftingBookCategory.MISC,
                "",
                key
            )
        )
    }

    /**
     * 改色配方：任意颜色的同形状灯 + 目标色的荧石粉 → 目标色的该形状灯。
     *
     * 参照原版羊毛染色（`data/minecraft/recipe/dye_<color>_wool.json`）：
     * 每种目标色一条无序配方，原料是"除目标色以外的其余 17 种"灯，
     * 因此同色不会被重复染色。
     */
    private fun registerRecolorRecipes() {
        LampShape.entries.forEach { shape ->
            for (target in RECOLOR_TARGETS) {
                val illumarSchema = RebarRegistry.ITEMS[LampKeys.illumarKey(target)] ?: continue
                val result = lampResultOf(shape, target) ?: continue

                // 源 = 除目标色外的全部颜色。合并形状按 PDC 颜色精确匹配，其余按 schema 模糊匹配。
                val sourceChoice = lampSourceChoiceOf(shape, RECOLOR_SOURCES.filter { it != target }) ?: continue

                registerShapeless(
                    LampKeys.recolorRecipeKey(shape, target),
                    result,
                    listOf(choiceOf(illumarSchema), sourceChoice)
                )
            }
        }
    }

    /**
     * 洗白配方：任意有色（含彩虹）的同形状灯 + 水桶 → 无色灯。
     *
     * 水桶的原版物品属性带 `craftRemainder(BUCKET)`，合成后空桶会自动返还。
     */
    private fun registerWashRecipes() {
        LampShape.entries.forEach { shape ->
            val result = lampResultOf(shape, LampColor.COLORLESS) ?: return@forEach
            val sourceChoice = lampSourceChoiceOf(shape, WASHABLE_SOURCES) ?: return@forEach

            registerShapeless(
                LampKeys.washRecipeKey(shape),
                result,
                listOf(vanillaChoice(Material.WATER_BUCKET), sourceChoice)
            )
        }
    }
}
