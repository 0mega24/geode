package dev.omega24.geode.module.menu

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.PetInfo
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Space
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.PageButton
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.choice
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.slot
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** The pets of a page: a grid with the level below each, or a list with the way to the next level. */
class Pets private constructor(screen: GeodeMenu, slots: List<Int>, private val isList: Boolean) : PagePlan(screen) {
    private inner class Pet(slot: Int) {
        val stack = screen.stack(slot)
        private val level = LEVEL
            .find(stack.plainName)
            ?.groupValues
            ?.get(1)
            .orEmpty()
        private val real = PetInfo(stack.hidden ?: CompoundTag()).let { info ->
            (Rarity.of(stack) ?: info.rarity(stack.hoverName.coded))
                ?.let { info.past(SkyItems.catalog?.pets, it)?.level }
        }
        private val shown = PetInfo.level(level, real, screen.style.petLevel.value)
        val name = stack.hoverName.coded.substringAfter("] ")
        val title = stack.hoverName.coded.replaceFirst("[Lvl $level]", "[Lvl $shown]")

        /** Of one line at a time, as a pet at its highest level is done too. */
        val state = MenuItemState.CHOSEN.takeIf { out -> stack.lore.any { MenuItemState.of("", listOf(it)) == out } }

        /** Null at the highest level. */
        val share = stack.lore.firstNotNullOfOrNull { NEXT.find(it) }?.let { it.groupValues[1].toFloat() / 100 }
        val number = if (share == null) "§6$shown" else "§7$shown"
        val press = Press(slot = slot)
    }

    private val pets = slots.map(::Pet)
    override val order = slots
    override val away = buttons(slots + HEAD)
    override val extra =
        listOf(PageButton(ItemStack(Items.WRITABLE_BOOK), CHEST, click = { screen.edit(true) }))

    override fun StyledComponents.content() = if (isList) {
        val lines = pets.map { line(it.stack, LineText(it.name, it.number, share = it.share), it.state, it.press) }
        groups(heading(), grid(lines, LISTS))
    } else {
        val out = pets.firstOrNull { it.state != null }?.title
        groups(heading(out.orEmpty()), grid(pets.map { small(it) }, WIDE, Space.APART))
    }

    /** The button is for a level past the highest one. */
    private fun StyledComponents.heading(out: String = "") =
        headline("Pets", out, choice("Level", screen.style.petLevel) { screen.changed() })

    private fun StyledComponents.small(pet: Pet) =
        centred(
            slot(pet.stack, pet.state, Rarity.of(pet.stack), press = pet.press),
            row(pet.number, isSmall = true),
        )

    companion object {
        private const val CHEST = "As a chest, with your inventory"
        private const val WIDE = 10
        private const val LISTS = 3
        private const val HEAD = 4
        private val TITLE by HypixelValues.pattern("menus.pets")
        private val LEVEL by HypixelValues.pattern("items.pet_name")
        private val NEXT by HypixelValues.pattern("items.pet_progress")

        fun of(screen: GeodeMenu): Pets? {
            val how = screen.style.pets()
            if (how == "chest" || !TITLE.matches(screen.name)) return null
            val slots = (0 until screen.size).filter { LEVEL.containsMatchIn(screen.stack(it).plainName) }
            return if (slots.isEmpty()) null else Pets(screen, slots, how == "list")
        }
    }
}
