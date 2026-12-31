package dev.omega24.geode.core

/**
 * A list with one row for each thing. In the file it is still one text, such as `zealot aqua, ghost pink`, and only
 * the row that you change is written anew: all others stay word for word, also one that nobody can read.
 */
class ListSetting(
    /** What the + adds, such as `Add a mob`. */
    val add: String,
    /** What stands behind the last space of a row, such as its colour. */
    val second: Kind<*>? = null,
    /** What counts for a row without its [second]. */
    val start: String = "",
    /** Whether a row is `name = command`. */
    val isPair: Boolean = false,
    /** When there is nothing else to choose from. */
    val known: List<String> = emptyList(),
    /** For a list of keys: the name of the game for one of them. They have spaces between. */
    val key: ((String) -> String)? = null,
    /** More than so many do nothing. */
    val most: Int = Int.MAX_VALUE,
    /** A whole row, which stands in an empty one until you write. */
    val example: String = "",
    private val fits: (String) -> Boolean = { true },
) : Kind<String>() {
    /** [second] is empty when a row has none. One that is not [isRead] does nothing, and stays. */
    class SettingRow(val first: String, val second: String, val isRead: Boolean)

    private val between = if (key == null) ',' else ' '

    override fun parse(text: String) = text

    fun split(text: String) = text.split(between).map(String::trim).filter(String::isNotEmpty)

    fun join(rows: List<String>) = rows.filter(String::isNotBlank).joinToString(if (key == null) ", " else " ")

    fun read(row: String): SettingRow {
        if (isPair) {
            val (first, second) = listOf(row.substringBefore('='), row.substringAfter('=', "")).map(String::trim)
            return SettingRow(first, second, first.isNotEmpty() && second.isNotEmpty())
        }
        val last = row.substringAfterLast(' ', "")
        val hasSecond = last.isNotEmpty() && second?.parse(last) != null
        val first = if (hasSecond) row.substringBeforeLast(' ').trim() else row
        val isRead = when {
            key != null -> Key.find(key(row)) != null
            known.isNotEmpty() -> known.any { it.equals(first, ignoreCase = true) }
            else -> fits(first)
        }
        return SettingRow(first, if (hasSecond) last else start, isRead)
    }

    /** What you typed can hold no sign that would make two rows of it. */

    /** You may also write all of `name = command` as the name. */
    fun write(first: String, second: String): String {
        val name = first.replace(between, ' ').trim()
        val rest = second.replace(between, ' ').trim()
        return when {
            isPair && rest.isEmpty() -> "${name.substringBefore('=').trim()} = ${name.substringAfter('=', "").trim()}"
            isPair -> "${name.replace("=", "").trim()} = $rest"
            this.second != null -> "$name $rest"
            else -> name
        }
    }

    fun missing(text: String) = known.filter { one -> split(text).none { it.equals(one, ignoreCase = true) } }
}
