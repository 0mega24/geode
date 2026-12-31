package dev.omega24.geode.rei

import dev.omega24.geode.data.Amount
import dev.omega24.geode.data.Recipe
import dev.omega24.geode.data.Recipe.RecipeKind
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.RecipePageOpener
import me.shedaniel.math.Point
import me.shedaniel.math.Rectangle
import me.shedaniel.rei.api.client.gui.Renderer
import me.shedaniel.rei.api.client.gui.widgets.Widget
import me.shedaniel.rei.api.client.gui.widgets.Widgets
import me.shedaniel.rei.api.client.registry.display.DisplayCategory
import me.shedaniel.rei.api.common.category.CategoryIdentifier
import me.shedaniel.rei.api.common.display.Display
import me.shedaniel.rei.api.common.display.DisplaySerializer
import me.shedaniel.rei.api.common.entry.EntryIngredient
import me.shedaniel.rei.api.common.util.EntryStacks
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Items
import java.util.Optional

class RecipeDisplay(val recipe: Recipe) : Display {
    val inputs = recipe.inputs.map { if (it == null) EntryIngredient.empty() else entry(it) }
    val outputs = recipe.outputs.map(::entry)

    override fun getInputEntries() = inputs

    override fun getOutputEntries() = outputs

    override fun getCategoryIdentifier() = RecipeCategory.id(recipe.kind)

    override fun getDisplayLocation(): Optional<Identifier> = Optional.empty()

    // Recipes never go over the network.
    override fun getSerializer(): DisplaySerializer<out Display>? = null

    private fun entry(amount: Amount): EntryIngredient = EntryIngredient.of(EntryStacks.of(SkyItems.stack(amount)))
}

/** One look for all kinds: what goes in at the left, an arrow, what comes out at the right, words around it. */
class RecipeCategory(val kind: RecipeKind) : DisplayCategory<RecipeDisplay> {
    private val rows = if (kind == RecipeKind.DROPS) 4 else 3
    private val inColumns = if (kind == RecipeKind.DROPS) 1 else 3
    private val outColumns = if (kind == RecipeKind.DROPS) 7 else 1

    // Who sells or drops it stands above; crafting has nobody to name.
    private val head = if (kind == RecipeKind.SHOP || kind == RecipeKind.DROPS) TEXT else 0

    override fun getCategoryIdentifier() = id(kind)

    override fun getTitle(): Component =
        Component.literal(
            when (kind) {
                RecipeKind.CRAFTING -> "Crafting"
                RecipeKind.FORGE -> "Forge"
                RecipeKind.SHOP -> "Shop"
                RecipeKind.KAT -> "Kat"
                RecipeKind.DROPS -> "Drops"
                RecipeKind.STARS -> "Stars"
            },
        )

    override fun getIcon(): Renderer =
        EntryStacks.of(
            when (kind) {
                RecipeKind.CRAFTING -> Items.CRAFTING_TABLE
                RecipeKind.FORGE -> Items.ANVIL
                RecipeKind.SHOP -> Items.EMERALD
                RecipeKind.KAT -> Items.BONE
                RecipeKind.DROPS -> Items.IRON_SWORD
                RecipeKind.STARS -> Items.NETHER_STAR
            },
        )

    override fun getDisplayHeight() = 2 * EDGE + head + rows * SLOT + TEXT

    override fun getDisplayWidth(display: RecipeDisplay) =
        maxOf(
            150,
            2 * EDGE + (inColumns + outColumns) * SLOT + ARROW + 2 * GAP + if (hasButton(display)) GAP + BUTTON else 0,
        )

    private fun hasButton(display: RecipeDisplay) =
        display.recipe.outputs.isNotEmpty() && RecipePageOpener.makes(display.recipe)

    override fun setupDisplay(display: RecipeDisplay, bounds: Rectangle): List<Widget> {
        val recipe = display.recipe
        val top = bounds.y + EDGE + head
        val out = mutableListOf<Widget>(Widgets.createRecipeBase(bounds))
        if (head > 0) out += label(recipe.title, bounds.x + EDGE + 1, bounds.y + EDGE)
        if (recipe.note.isNotEmpty()) out += label(recipe.note, bounds.x + EDGE + 1, top + rows * SLOT + 3)

        fun grid(all: List<EntryIngredient>, columns: Int, left: Int, isInput: Boolean) {
            // Few things stand in the middle of their place; a crafting table always shows all nine slots.
            val used = (all.size + columns - 1) / columns
            val y = top + (rows - used).coerceAtLeast(0) * SLOT / 2
            for ((i, entry) in all.withIndex()) {
                val slot =
                    Widgets.createSlot(Point(left + i % columns * SLOT + 1, y + i / columns * SLOT + 1)).entries(entry)
                out += if (isInput) slot.markInput() else slot.markOutput()
            }
        }
        val arrow = bounds.x + EDGE + inColumns * SLOT + GAP
        grid(display.inputs, inColumns, bounds.x + EDGE, true)
        out += Widgets.createArrow(Point(arrow, top + rows * SLOT / 2 - 8))
        grid(display.outputs, outColumns, arrow + ARROW + GAP, false)
        if (hasButton(display)) {
            val place = Rectangle(bounds.maxX - EDGE - BUTTON, top + rows * SLOT / 2 - 8, BUTTON, 16)
            out += Widgets
                .createButton(place, Component.literal("Craft"))
                .onClick { RecipePageOpener.open(recipe.outputs[0].id) }
                .tooltipLine(Component.literal("Opens it at Hypixel's crafting table"))
        }
        return out
    }

    private fun label(text: String, x: Int, y: Int) =
        Widgets
            .createLabel(Point(x, y), Component.literal(text))
            .leftAligned()
            .noShadow()
            .color(0xFF404040.toInt(), 0xFFBBBBBB.toInt())

    companion object {
        private const val EDGE = 5
        private const val SLOT = 18
        private const val ARROW = 24
        private const val GAP = 5
        private const val TEXT = 11
        private const val BUTTON = 36

        fun id(kind: RecipeKind): CategoryIdentifier<RecipeDisplay> = CategoryIdentifier
            .of("geode", kind.name.lowercase())
    }
}
