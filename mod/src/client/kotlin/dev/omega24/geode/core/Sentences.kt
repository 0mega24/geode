package dev.omega24.geode.core

/** In fewer lines: each goes on with the next one unless [isApart] says of both that they are two. */
fun joined(lines: List<String>, isApart: (above: String, line: String) -> Boolean) =
    lines.fold(emptyList<String>()) { all, line ->
        if (all.isEmpty() || isApart(all.last(), line)) all + line else all.dropLast(1) + "${all.last()} $line"
    }

/** Hypixel breaks each text for its own width. Here it is whole again; what was a line by itself stays one. */
fun unbroken(lore: List<String>) = joined(lore) { above, line -> isApart(above.plain.trim(), line.plain) }

/**
 * Hypixel goes on to the next line after about 30 letters. So a shorter one before a word with a capital is a name or
 * an entry of a list, unless it has a [POINT] before it: those have a width of their own.
 */
private fun isApart(above: String, line: String): Boolean {
    val isNew = line.isBlank() || BULLET.containsMatchIn(line) || LABEL.containsMatchIn(line) || isLoud(line)
    val isDone = above.isEmpty() || above.last() in ".!?):=" || LABEL.containsMatchIn(above) || isLoud(above)
    if (isNew || isDone) return true
    if (GAIN.containsMatchIn(line)) return above.substringAfterLast(' ').first().isUpperCase()
    return CAPITAL.containsMatchIn(line) && above.length < SHORT && !above.startsWith(POINT)
}

/** `UNLOCKED`, a word that tells how it stands. */
private fun isLoud(line: String) = line.any(Char::isLetter) && line.none(Char::isLowerCase)

private const val SHORT = 28
private const val POINT = '■'
private val BULLET = Regex("""^\s*(?:[$POINT▶=•]|- )""")
private val GAIN = Regex("""^\s*[+-]\S""")
private val LABEL = Regex("""^\s*[A-Z][\w' ]{0,24}:(?: |$)""")
private val CAPITAL = Regex("""^\s*[A-Z\d]""")
