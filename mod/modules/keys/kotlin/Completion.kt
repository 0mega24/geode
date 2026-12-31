package dev.omega24.geode.module.keys

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.grouped
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Hint
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Warps

private const val MOST = 60
private val FLOORS = listOf("ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN")
val DUNGEONS = listOf(Hint("CATACOMBS_ENTRANCE", "Entrance")) +
    FLOORS.mapIndexed { i, floor -> Hint("CATACOMBS_FLOOR_$floor", "F${i + 1}") } +
    FLOORS.mapIndexed { i, floor -> Hint("MASTER_CATACOMBS_FLOOR_$floor", "M${i + 1}") }
internal val KUUDRA = listOf("NORMAL", "HOT", "BURNING", "FIERY", "INFERNAL").mapIndexed { i, tier ->
    Hint("KUUDRA_$tier", "T${i + 1}")
}

/** Those with all typed words in the text or the note; the ones that start with it come first. */
fun List<Hint>.fit(typed: String): List<Hint> {
    val words = typed.lowercase().split(' ', '_').filter { it.isNotEmpty() }
    return filter { hint -> "${hint.text} ${hint.note.orEmpty()}".lowercase().let { all -> words.all(all::contains) } }
        .sortedByDescending { it.text.startsWith(typed, ignoreCase = true) }
        .take(MOST)
}

/** What stands behind the commands of Hypixel, so that Tab can finish it. */
internal fun Scope.completion() {
    fun items(
        typed: String,
    ) = if (typed.isBlank()) emptyList() else SkyItems.catalog?.find(typed.trim(), MOST).orEmpty()
    val names = { typed: String -> items(typed).map { Hint(SkyItems.name(it.id)) }.distinctBy { it.text } }
    val warps = Warps.entries.map { Hint(it.word, it.title) }
    Chats.hint(this, "warp") { warps.fit(it) }
    Chats.hint(this, "gfs") { typed ->
        Sacks.all.entries
            .filter { it.value > 0 }
            .sortedByDescending { it.value }
            .map { (id, count) -> Hint(id.replace('-', ':'), "${grouped(count)} in the sacks") }
            .fit(typed)
    }
    Chats.hint(this, "viewrecipe") { typed ->
        items(typed).map { Hint(it.id.replace('-', ':'), SkyItems.name(it.id)) }
    }
    Chats.hint(this, "bz", names)
    Chats.hint(this, "ahs", names)
    Chats.hint(this, "joindungeon") { DUNGEONS.fit(it) }
    Chats.hint(this, "joinkuudra") { KUUDRA.fit(it) }
    Chats.hint(this, "joininstance") { (DUNGEONS + KUUDRA).fit(it) }
    Chats.hint(this, "viewstash") { listOf(Hint("item"), Hint("material")).fit(it) }
}
