package dev.omega24.geode.module.itemlook

import com.mojang.blaze3d.Blaze3D
import dev.omega24.geode.game.ItemLook
import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.game.TrimFolder
import dev.omega24.geode.game.TrimTemplate
import dev.omega24.geode.game.TrimTextures
import dev.omega24.geode.ui.Pick
import dev.omega24.geode.ui.Picks
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.dropDown
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.nio.file.Path
import kotlin.io.path.createDirectories

/** The pattern on a piece of armor, in the colors of a material or in your own. */
class TrimPart(private val page: PageWheel, private val stack: () -> ItemStack) {
    private val patterns = Wardrobe.patterns()
    private val materials = Wardrobe.materials()
    private val look get() = ItemLooks.of(stack()) ?: ItemLook()
    private val now get() = look.trim?.split(' ').orEmpty()
    private val pattern get() = now.getOrNull(0) ?: patterns.firstOrNull()?.id.orEmpty()
    private val material get() = materials.find { it.id == now.getOrNull(1) } ?: materials.first()
    private val picker = ColorPicker(
        page,
        Colored(
            now = { look.trimColors?.singleOrNull() },
            usual = { material.color },
            set = { color -> color?.let { paint(listOf(it)) } },
            blend = Blended(
                set = ::paint,
                isNow = { it == look.trimColors },
                moves = Moves(
                    isOn = { look.trimMoves == true },
                    turn = { wear { copy(trim = "$pattern ${material.id}", trimMoves = it.takeIf { it }) } },
                    told = "Colors run through the trim",
                ),
            ),
        ),
    )

    /** What the picture in a slot shows is the material that is nearest to the middle of them. */
    private fun paint(colors: List<Int>) {
        val near = materials.minBy { Wardrobe.distance(it.color, colors[colors.size / 2]) }
        ItemLooks.change(stack()) { copy(trim = "$pattern ${near.id}", trimColors = colors) }
    }

    private fun wear(new: ItemLook.() -> ItemLook) {
        fault = null
        ItemLooks.change(stack(), new)
        page.renew()
    }

    private fun wearFile(name: String) = wear { copy(trim = "$pattern ${material.id}", trimFile = name) }

    /** What is wrong with the files that were dropped last. */
    private var fault: String? = null

    fun take(files: List<Path>) {
        val taken = TrimFolder.OWN.take(files)
        taken.name?.let(::wearFile)
        fault = taken.fault
    }

    fun StyledComponents.trims(): Box {
        if (patterns.isEmpty()) return text("§7This server has no trims")
        val file = look.trimFile
        val wrong = file?.let(TrimFolder.OWN::fault)
        val end = folder(fault ?: wrong)
        return when {
            wrong != null -> groups(pattern(), end)
            file != null && !TrimTextures.isGray(file) -> groups(rows(pattern(), text("§7It has its own colors")), end)
            else -> groups(rows(pattern(), material()), with(picker) { colors() }, end)
        }
    }

    /** The files come first. */
    private fun StyledComponents.pattern(): Box {
        val files = TrimFolder.OWN.names().map { Choice(it, it, ItemStack(Items.PAINTING)) }
        val file = look.trimFile
        val chosen = if (file == null) patterns.find { it.id == now.getOrNull(0) } else files.find { it.id == file }
        return choices("Pattern", files + patterns, chosen, file ?: VANILLA) { one ->
            if (one in files) wearFile(one.id) else wear { copy(trim = "${one.id} ${material.id}", trimFile = null) }
        }
    }

    private fun StyledComponents.material(): Box {
        val isOwn = look.trimColors != null
        val chosen = materials.takeUnless { isOwn }?.find { it.id == now.getOrNull(1) }
        return choices("Material", materials, chosen, if (isOwn) "Custom" else VANILLA) {
            wear { copy(trim = "$pattern ${it.id}", trimColors = null) }
        }
    }

    /** How a trim of your own gets here, or why it did not. */
    private fun StyledComponents.folder(fault: String?) = headed(
        text(if (fault == null) "§7Drop a PNG here for a new trim" else "§c$fault", isSmall = true),
        button(if (TrimFolder.OWN.names().isEmpty()) "Get template" else "Open folder") { openFolder() },
    )

    /** An empty one gets the template first. */
    private fun openFolder() {
        val folder = TrimFolder.OWN
        folder.path.createDirectories()
        if (folder.names().isEmpty()) TrimTemplate.write(folder.path)
        folder.changed()
        Blaze3D.openPath(folder.path)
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
