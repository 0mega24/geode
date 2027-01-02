package dev.omega24.geode.module.itemlook

import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.game.NameLetter
import dev.omega24.geode.game.letters
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.controls
import dev.omega24.geode.ui.components.slots
import dev.omega24.geode.ui.components.wordTip
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/** The name of an item with a button for each look of its letters. */
class NamePart(wheel: PageWheel) {
    private var stack = ItemStack.EMPTY
    private val field = NameField(::keep, wheel.renew)
    private val picker = ColorPicker(
        wheel,
        Colored(
            now = { marked().firstOrNull()?.color },
            usual = { Theme.text },
            set = { color -> field.change { colored(it, color) } },
            hasDefault = true,
            blend = Blended(
                set = { colors -> field.change { gradient(it, colors) } },
                isNow = { colors -> field.letters.run { this == gradient(field.range, colors) } },
                moves = Moves(
                    isOn = { marked().any { it.isMoving } },
                    turn = { isMoving -> field.change { changed(it) { copy(isMoving = isMoving) } } },
                    told = "Colors run through the letters",
                ),
            ),
        ),
    )

    fun show(stack: ItemStack) {
        this.stack = stack
        field.show(ItemLooks.of(stack)?.name ?: stack.hoverName.letters)
    }

    private fun keep() {
        val name = field.letters.ifEmpty { null }
        ItemLooks.change(stack) { copy(name = name) }
    }

    fun StyledComponents.name(): Box = groups(
        rows(
            controls({ NameField.HIGH }) { clicks, width -> field.draw(this, clicks, width, stack.hoverName.plain) },
            row("§7${told()}", isSmall = true),
        ),
        rows(
            headed("Style", button("Plain") { field.change { changed(it) { NameLetter(text) } } }),
            slots(formats(), FORMATS.size),
        ),
        with(picker) { colors() },
    )

    /** What the buttons below change now. */
    private fun told() = when (val count = field.markedCount) {
        0 -> "Changes all letters. Drag to mark some"
        1 -> "Changes 1 letter"
        else -> "Changes $count letters"
    }

    fun release() = field.release()

    private fun marked() = field.letters.slice(field.range)

    private fun StyledComponents.formats() = FORMATS.map { (format, title) ->
        val letter = Component.literal(title.take(1)).withStyle(format)
        val isOn = marked().run { isNotEmpty() && all { format in it.formats } }
        button(SQUARE, SQUARE, Press(wordTip(title)) { field.change { toggled(it, format) } }, isOn) { isLit ->
            val x = (SQUARE - font.width(letter) + 1) / 2
            text(letter, x, (SQUARE - font.lineHeight) / 2 + 1, if (isLit || isOn) Theme.text else Theme.quiet)
        }
    }

    private companion object {
        const val SQUARE = 16

        val FORMATS = listOf(
            ChatFormatting.BOLD to "Bold",
            ChatFormatting.ITALIC to "Italic",
            ChatFormatting.UNDERLINE to "Underlined",
            ChatFormatting.STRIKETHROUGH to "Struck out",
            ChatFormatting.OBFUSCATED to "Scrambled",
        )
    }
}
