package dev.omega24.geode.module.menu

import dev.omega24.geode.core.VANILLA
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.LevelWay
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.PetInfo
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Space
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.choice
import dev.omega24.geode.ui.components.gap
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.middle
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.steady
import net.minecraft.nbt.CompoundTag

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
        val name = stack.hoverName.coded.substringAfter("] ")

        /** Of one line at a time, as a pet at its highest level is done too. */
        val state = MenuItemState.CHOSEN.takeIf { out -> stack.lore.any { MenuItemState.of("", listOf(it)) == out } }

        /** Null at the highest level. */
        val share = stack.lore.firstNotNullOfOrNull { NEXT.find(it) }?.let { it.groupValues[1].toFloat() / 100 }
        val press = Press(slot = slot)

        fun title(how: String) = stack.hoverName.coded
            .replaceFirst("[Lvl $level]", "[Lvl ${LevelWay.write(level, real, how)}]")

        fun number(how: String) = (if (share == null) "§6" else "§7") + LevelWay.write(level, real, how)
    }

    private val pets = slots.map(::Pet)
    override val order = slots
    override val away = buttons(slots + HEAD)

    override fun StyledComponents.content() = if (isList) {
        groups(heading(row("")), grid(pets.map { long(it) }, LISTS))
    } else {
        val out = pets.firstOrNull { it.state != null }
        groups(
            heading(inEachWay { row(out?.title(it).orEmpty()) }),
            small(pets),
        )
    }

    /** The button is for a level past the highest one. */
    private fun StyledComponents.heading(out: Box) =
        headline(ends(row("Pets"), out), choice(screen.style.petLevel) { screen.changed() })

    /** What has a level in it takes the room that it needs in the widest way, or the button would leave the mouse. */
    private fun inEachWay(box: (how: String) -> Box) =
        LevelWay.KIND.choices.let { ways -> steady(ways.map(box), ways.indexOf(screen.style.petLevel.value)) }

    private fun StyledComponents.long(pet: Pet) = inEachWay {
        line(pet.stack, LineText(pet.name, pet.number(it), share = pet.share), pet.state, pet.press)
    }

    /** As close as their slots let them be. Longer numbers make more rows and not a wider page. */
    private fun StyledComponents.small(pets: List<Pet>): Box {
        val all = middle(
            grid(
                pets.map {
                    val number = row(it.number(screen.style.petLevel.value), isSmall = true)
                    centred(slot(it.stack, it.state, press = it.press), number)
                },
                WIDE,
                Space.APART,
            ),
        )
        return Box(grid(List(WIDE) { gap() }, WIDE, Space.APART).need, lay = all.lay)
    }

    companion object {
        private const val WIDE = 10
        private const val LISTS = 3
        private const val HEAD = 4
        private val TITLE by HypixelValues.pattern("menus.pets")
        private val LEVEL by HypixelValues.pattern("items.pet_name")
        private val NEXT by HypixelValues.pattern("items.pet_progress")

        fun of(screen: GeodeMenu): Pets? {
            val how = screen.style.pets()
            if (how == VANILLA || !TITLE.matches(screen.name)) return null
            val slots = (0 until screen.size).filter { LEVEL.containsMatchIn(screen.stack(it).plainName) }
            return if (slots.isEmpty()) null else Pets(screen, slots, how == "list")
        }
    }
}
