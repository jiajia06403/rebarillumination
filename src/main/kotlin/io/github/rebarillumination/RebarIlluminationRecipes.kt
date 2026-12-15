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
import io.github.rebarillumination.util.LampCore
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.RecipeChoice
import org.bukkit.inventory.ShapedRecipe
import org.bukkit.inventory.ShapelessRecipe
import org.bukkit.inventory.recipe.CraftingBookCategory

object RebarIlluminationRecipes {

    /** 改色目标色 = 所有有荧石粉的颜色（无色灯没有荧石粉，不能作为改色目标）。 */
    private val RECOLOR_TARGETS = LampColor.entries.filter { it.hasIllumar }

    /** 已注册的灯形状配方条数，仅用于启动日志自检（应为 Σ 形状图案数 × 颜色数 = 108）。 */
    private var registeredShapeRecipes = 0

    /** 改色 / 洗白 / 换灯芯 / 取芯配方条数，启动日志自检用（预期 85 / 5 / 115 / 5）。 */
    private var recolorRecipes = 0
    private var washRecipes = 0
    private var recoreRecipes = 0
    private var uncoreRecipes = 0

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

        // 换灯芯：灯 + 新灯芯方块 → 同色灯（新灯芯），旧灯芯合成后由事件返还。
        registerRecoreRecipes()

        // 取回灯芯：灯单独放入合成格 → 同色无芯灯，旧灯芯合成后由事件返还。
        registerUncoreRecipes()

        RebarIlluminationAddon.instance.logger.info(
            "已注册 $registeredShapeRecipes 条灯具合成配方" +
                "（改色 $recolorRecipes / 洗白 $washRecipes / 换灯芯 $recoreRecipes / 取芯 $uncoreRecipes，" +
                "可选灯芯 ${LampCore.entries.count { !it.isEmpty }} 种）"
        )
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
     *
     * 产物恒为「无灯芯」的空芯灯（见 [lampResultOf]），灯芯由玩家后续装填。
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
     * 合并后没有 `sphere_lamp_<color>` 物品 key，故走 [LampVariants.variantStack] 现场构造变体 stack。
     * 灯芯取 [LampCore.CRAFT_DEFAULT]（无灯芯）：新合成的灯只有外壳，装芯由换芯配方 / 手持右键完成。
     * 改色 / 洗白 / 换芯这三类配方只借用这里的颜色占位，真正结果由 [LampRecipeListener] 按输入灯重算。
     */
    private fun lampResultOf(shape: LampShape, color: LampColor): ItemStack? =
        LampVariants.variantStack(shape, color, LampCore.CRAFT_DEFAULT)

    /**
     * 某形状灯的「原料选择器」。
     *
     * 颜色 / 灯芯都由 PDC 决定，配方原料按物品类型匹配即可（不比较组件）——
     * 这样任意颜色、任意灯芯的灯都能作为改色 / 洗白 / 换灯芯的原料，
     * 具体结果由 [LampRecipeListener] 按输入灯的实际颜色与灯芯重算。
     */
    private fun lampSourceChoiceOf(shape: LampShape): ItemChoice? =
        LampVariants.anyVariantChoice(shape)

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

    /**
     * 派生配方（改色 / 洗白 / 换灯芯 / 取芯）的配方书分组名。
     *
     * 同 group + 同 [CraftingBookCategory] 的配方在客户端配方书合并为每形状 1 个轮播按钮
     * （同原版羊毛染色机制）；灯具本体配方保持不分组，逐色可点。
     */
    private fun derivedGroup(shape: LampShape): String = "${shape.blockKeyPrefix}_derived"

    /** 注册一条无序 Rebar 配方，原料用 [ItemChoice] 直接描述。 */
    private fun registerShapeless(
        key: NamespacedKey,
        result: ItemStack,
        ingredients: List<ItemChoice>,
        group: String
    ) {
        ShapelessRecipeType.addRecipe(
            ShapelessRebarRecipe(
                ingredients,
                FluidOrItem.Item(result),
                CraftingBookCategory.MISC,
                group,
                key
            )
        )
    }

    /**
     * 改色配方：任意颜色的同形状灯 + 目标色的荧石粉 → 目标色的该形状灯。
     *
     * 参照原版羊毛染色（`data/minecraft/recipe/dye_<color>_wool.json`）：
     * 每种目标色一条无序配方，原料是「目标色的荧石粉 + 任意颜色 / 灯芯的同类灯」，
     * 同色的那一种由 [LampRecipeListener] 把结果置空，避免重复染色。
     */
    private fun registerRecolorRecipes() {
        LampShape.entries.forEach { shape ->
            for (target in RECOLOR_TARGETS) {
                val illumarSchema = RebarRegistry.ITEMS[LampKeys.illumarKey(target)] ?: continue
                val result = lampResultOf(shape, target) ?: continue

                // 源 = 任意颜色 / 灯芯的同类灯（结果颜色由监听器重算，保留灯芯）。
                val sourceChoice = lampSourceChoiceOf(shape) ?: continue

                registerShapeless(
                    LampKeys.recolorRecipeKey(shape, target),
                    result,
                    listOf(choiceOf(illumarSchema), sourceChoice),
                    derivedGroup(shape)
                )
                recolorRecipes++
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
            val sourceChoice = lampSourceChoiceOf(shape) ?: return@forEach

            registerShapeless(
                LampKeys.washRecipeKey(shape),
                result,
                listOf(vanillaChoice(Material.WATER_BUCKET), sourceChoice),
                derivedGroup(shape)
            )
            washRecipes++
        }
    }

    /**
     * 换灯芯配方：任意灯（含无芯灯，等于「装芯」）+ 目标灯芯方块 → 同色、目标灯芯的灯。
     *
     * 原版合成结果固定，无法表达「保留原颜色」与「返还旧灯芯」，因此：
     *  - 结果颜色由 [LampRecipeListener] 在 `PrepareItemCraftEvent` 按输入灯重算；
     *  - 旧灯芯由 [LampRecipeListener] 在 `CraftItemEvent` 合成后返还到背包（等价于水桶返还空桶）；
     *    输入是无芯灯时没有旧芯可返还。
     *
     * [LampCore.EMPTY] 没有原料，必须跳过：否则会注册一条「原料为空的废配方」。
     */
    private fun registerRecoreRecipes() {
        LampShape.entries.forEach { shape ->
            val sourceChoice = lampSourceChoiceOf(shape) ?: return@forEach
            for (core in LampCore.entries) {
                val material = core.recipeMaterial ?: continue
                // 占位结果（白色 + 目标灯芯）；实际颜色由监听器按输入灯覆盖。
                val result = LampVariants.variantStack(shape, LampColor.WHITE, core) ?: continue
                registerShapeless(
                    LampKeys.recoreRecipeKey(shape, core),
                    result,
                    listOf(sourceChoice, vanillaChoice(material)),
                    derivedGroup(shape)
                )
                recoreRecipes++
            }
        }
    }

    /**
     * 取回灯芯配方：任意灯（单独一格）→ 同色无芯灯，旧灯芯合成后由事件返还。
     *
     * 单原料无序配方，因此「把灯单独放进合成格」即可拆芯；结果颜色由 [LampRecipeListener] 按输入灯重算。
     * 输入本身已是无芯灯时监听器把结果置空，避免无意义地消耗一次合成。
     */
    private fun registerUncoreRecipes() {
        LampShape.entries.forEach { shape ->
            val sourceChoice = lampSourceChoiceOf(shape) ?: return@forEach
            // 占位结果（白色 + 无灯芯）；实际颜色由监听器按输入灯覆盖。
            val result = LampVariants.variantStack(shape, LampColor.WHITE, LampCore.EMPTY) ?: return@forEach
            registerShapeless(
                LampKeys.uncoreRecipeKey(shape),
                result,
                listOf(sourceChoice),
                derivedGroup(shape)
            )
            uncoreRecipes++
        }
    }
}
