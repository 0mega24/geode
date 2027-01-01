package dev.omega24.geode.module.menu

import com.google.gson.JsonObject
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.plainName
import net.minecraft.world.item.ItemStack

/** Your names for sets, and which ones are pinned, for each profile. A set is known by its number over all pages. */
class Pins {
    private val file = ProfileFile("sets.json")

    private fun note(kind: String, number: Int) = (file.json[kind] as? JsonObject)?.get("$number") as? JsonObject

    fun isPinned(kind: String, number: Int) = note(kind, number)?.has("pin") == true

    fun hasAny(kind: String) =
        (file.json[kind] as? JsonObject)?.entrySet().orEmpty().any { (it.value as? JsonObject)?.has("pin") == true }

    fun name(kind: String, number: Int): String? = note(kind, number)?.get("name")?.asString

    fun turn(kind: String, number: Int) = change(kind, number) {
        if (has("pin")) remove("pin") else addProperty("pin", true)
    }

    /** Nothing gives it the name of its pieces again. */
    fun rename(kind: String, number: Int, name: String) = change(kind, number) {
        if (name.isEmpty()) remove("name") else addProperty("name", name)
    }

    private fun change(kind: String, number: Int, change: JsonObject.() -> Unit) = file.change {
        val all = get(kind) as? JsonObject ?: JsonObject().also { add(kind, it) }
        val note = all["$number"] as? JsonObject ?: JsonObject().also { all.add("$number", it) }
        note.change()
    }

    companion object {
        private val SIGNS = Regex("""[^\w' -]""")
        private val SMALL = setOf("of", "the")

        fun name(items: List<ItemStack>) = common(
            items.filterNot { it.isEmpty || Outfits.isPane(it) }.map {
                it.plainName to it.hidden?.getStringOr("modifier", "").orEmpty()
            },
        )

        /**
         * [name] with fewer and fewer of its words, as long as it can not be taken for another one of [all]: first
         * without its last ones, then without its first ones.
         */
        fun shorter(name: String, all: List<String>): List<String> {
            val words = name.split(' ')
            val others = all.filter { it != name }
            val counts = words.size - 1 downTo 1
            return listOf<(Int) -> List<String>>(words::take, words::takeLast).flatMap { part ->
                counts.map { part(it).joinToString(" ") }.takeWhile { short ->
                    others.none { "$it ".startsWith("$short ") || " $it".endsWith(" $short") }
                }
            }
        }

        /** The one of them that still says something when its end is cut: a single word if there is one. */
        fun shortest(name: String, all: List<String>): String {
            val shorter = shorter(name, all)
            return shorter.firstOrNull { ' ' !in it } ?: shorter.lastOrNull() ?: name
        }

        /** What the names of the pieces share: `Divan` for a helmet and boots of Divan. The reforge is left out. */
        fun common(pieces: List<Pair<String, String>>): String {
            val all = pieces.map { (name, reforge) ->
                val words = name
                    .replace(SIGNS, "")
                    .trim()
                    .split(' ')
                    .filter(String::isNotEmpty)
                val first = reforge.split('_').filter(String::isNotEmpty)
                val hasReforge = words.size > first.size && first.indices.all { words[it].equals(first[it], true) }
                if (hasReforge) words.drop(first.size) else words
            }
            val shared = all
                .flatMap { words ->
                    words.indices.flatMap { from -> (from + 1..words.size).map { words.subList(from, it) } }
                }.filter { run -> all.count { it.windowed(run.size).any(run::equals) } > 1 }
                .maxByOrNull { it.size }
            val name = shared ?: all.firstOrNull()?.let { if (it.size > 1) it.dropLast(1) else it }.orEmpty()
            return name.dropWhile { it in SMALL }.joinToString(" ")
        }
    }
}
