package dev.omega24.geode.module.itemlook

import dev.omega24.geode.game.ItemLook
import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.ui.Pick
import dev.omega24.geode.ui.Picks
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.dropDown
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/** The pattern on a piece of armor, in the colors of a material or in your own. */
class TrimPart(private val page: PageWheel, private val stack: () -> ItemStack) {
    private val patterns = Wardrobe.patterns()
    private val materials = Wardrobe.materials()
    private val look get() = ItemLooks.of(stack()) ?: ItemLook()
    private val now get() = look.trim?.split(' ').orEmpty()
    private val pattern get() = now.getOrNull(0) ?: patterns.firstOrNull()?.id
    private val material get() = materials.find { it.id == now.getOrNull(1) } ?: materials.first()
    private val picker = ColorPicker(
        page,
        Colored(
            now = { look.trimColors?.singleOrNull() },
            usual = { material.color },
            set = { color -> color?.let { paint(listOf(it)) } },
            blend = Blended(set = ::paint, isNow = { it == look.trimColors }),
        ),
    )

    /** What the picture in a slot shows is the material that is nearest to the middle of them. */
    private fun paint(colors: List<Int>) {
        val pattern = pattern ?: return
        val near = materials.minBy { Wardrobe.distance(it.color, colors[colors.size / 2]) }
        ItemLooks.change(stack()) { copy(trim = "$pattern ${near.id}", trimColors = colors) }
    }

    private fun wear(pattern: String, material: Choice, colors: List<Int>?) {
        ItemLooks.change(stack()) { copy(trim = "$pattern ${material.id}", trimColors = colors) }
        page.renew()
    }

    fun StyledComponents.trims(): Box {
        val pattern = pattern ?: return text("§7This server has no trims")
        val isOwn = look.trimColors != null
        val chosen = materials.takeUnless { isOwn }?.find { it.id == now.getOrNull(1) }
        return groups(
            rows(
                choices("Pattern", patterns, patterns.find { it.id == now.getOrNull(0) }) {
                    wear(it.id, material, look.trimColors)
                },
                choices("Material", materials, chosen, if (isOwn) "Custom" else VANILLA) { wear(pattern, it, null) },
            ),
            with(picker) { colors() },
        )
    }
}

private const val VANILLA = "Vanilla"

/** A list of [all] with the name of the [chosen] one, or else [none]. It shows most names whole. */
fun StyledComponents.choices(
    title: String,
    all: List<Choice>,
    chosen: Choice?,
    none: String = VANILLA,
    pick: (Choice) -> Unit,
): Box {
    val list = dropDown(Component.literal(chosen?.title ?: none), LIST) {
        Picks(all.map { Pick(Component.literal(it.title), it.stack) }, all.indexOf(chosen)) { pick(all[it]) }
    }
    return headed(title, list)
}

private const val LIST = 150
