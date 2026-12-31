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
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item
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

    override fun getDisplayHeight() =
        2 * EDGE + head + rows * SLOT + TEXT + if (RecipePageOpener.hasButtons) GAP + BUTTON else 0

    override fun getDisplayWidth(display: RecipeDisplay) = maxOf(
        150,
        2 * EDGE + (inColumns + outColumns) * SLOT + ARROW + 2 * GAP,
        if (RecipePageOpener.hasButtons) 2 * EDGE + width(CRAFT) + GAP + width(BOOK) else 0,
    )

    /** Room for the words, and for a picture at the left of them. */
    private fun width(words: String) = Minecraft.getInstance().font.width(words) + 2 * (ICON + GAP)

    /** In a row below each recipe, always at the same place. */
    private fun buttons(recipe: Recipe, bounds: Rectangle): List<Widget> {
        val y = bounds.maxY - EDGE - BUTTON

        fun button(words: String, icon: Item, x: Int, tip: String, click: () -> Unit) = listOf(
            Widgets
                .createButton(Rectangle(x, y, width(words), BUTTON), Component.literal("   $words"))
                .onClick { click() }
                .tooltipLine(Component.literal(tip)),
            Widgets
                .createSlot(Point(x + 3, y + 1))
                .entries(EntryIngredient.of(EntryStacks.of(icon)))
                .disableBackground()
                .disableHighlight()
                .disableTooltips()
                .notInteractable(),
        )
        val made = recipe.outputs.firstOrNull()?.takeIf { RecipePageOpener.makes(recipe) }
        val craft = made?.let {
            button(CRAFT, Items.CRAFTING_TABLE, bounds.x + EDGE, "Opens it on Hypixel's page, where you can craft it") {
                RecipePageOpener.open(it.id)
            }
        }
        val book =
            button(BOOK, Items.KNOWLEDGE_BOOK, bounds.maxX - EDGE - width(BOOK), "Opens Hypixel's list of recipes") {
                RecipePageOpener.openBook()
            }
        return craft.orEmpty() + book
    }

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
        if (RecipePageOpener.hasButtons) out += buttons(recipe, bounds)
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
        private const val BUTTON = 18
        private const val ICON = 16
        const val CRAFT = "Supercraft"
        const val BOOK = "Recipe book"

        fun id(kind: RecipeKind): CategoryIdentifier<RecipeDisplay> = CategoryIdentifier
            .of("geode", kind.name.lowercase())
    }
}
