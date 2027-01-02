package dev.omega24.geode.module.itemlook

import dev.omega24.geode.game.NameLetter
import dev.omega24.geode.game.colorAt
import net.minecraft.ChatFormatting
import net.minecraft.util.ARGB

/** What you can do to the letters of a name. None of it touches a letter outside of the marked ones. */
fun List<NameLetter>.changed(marked: IntRange, change: NameLetter.() -> NameLetter) =
    mapIndexed { i, letter -> if (i in marked) letter.change() else letter }

/** On for all of them, and off when all have it. */
fun List<NameLetter>.toggled(marked: IntRange, format: ChatFormatting): List<NameLetter> {
    val isOn = slice(marked).all { format in it.formats }
    return changed(marked) { copy(formats = if (isOn) formats - format else formats + format) }
}

/** A color of its own stands still. */
fun List<NameLetter>.colored(marked: IntRange, color: Int?) = changed(marked) { copy(color = color, isMoving = false) }

/** From the first of [colors] on the first marked letter to the last on the last one. */
fun List<NameLetter>.gradient(marked: IntRange, colors: List<Int>): List<NameLetter> {
    val step = (colors.size - 1.0) / (marked.last - marked.first).coerceAtLeast(1)
    return mapIndexed { i, letter ->
        if (i !in marked) letter else letter.copy(color = ARGB.transparent(colors.colorAt((i - marked.first) * step)))
    }
}

/**
 * The same name after you wrote in it, which is [text] now, with [after] letters behind the cursor. New letters look as
 * those they replace, or as the one before them.
 */
fun List<NameLetter>.written(text: String, after: Int): List<NameLetter> {
    val new = text.codePoints().toArray().map(Character::toString)
    val most = minOf(size, new.size) - after
    val before = (0 until most).firstOrNull { this[it].text != new[it] } ?: most
    val like = getOrNull(if (size - after > before) before else before - 1) ?: firstOrNull() ?: NameLetter()
    return take(before) + new.subList(before, new.size - after).map { like.copy(text = it) } + takeLast(after)
}
