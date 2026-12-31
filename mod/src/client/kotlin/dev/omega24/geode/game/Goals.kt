package dev.omega24.geode.game

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.readCount
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import net.minecraft.client.Minecraft

/** So many of an item, by the name that you wrote. An [amount] of 0 is a text that is only shown. */
data class Goal(val item: String, val amount: Long) {
    override fun toString() = if (amount == 0L) item else "${grouped(amount)} $item"
}

/** What you work for, for each profile. The first one is the one that counts now. */
object Goals {
    val changed = Signal<Unit>()
    private val file = ProfileFile("goals.json")

    /** What you looked at last in the craft helper. */
    var looked: Goal? = null

    val all: List<Goal> get() = file.json
        .getAsJsonArray(LIST)
        ?.map {
            val goal = it.asJsonObject
            Goal(goal["item"].asString, goal["amount"].asLong)
        }.orEmpty()

    internal fun start(scope: Scope) = with(scope) { StorageContents.changed.listen { changed.send(Unit) } }

    /** `80 Flawless Ruby`, `2x Enchanted Lapis`, or any text. */
    fun read(text: String): Goal? {
        val line = text.trim().ifEmpty { return null }
        val (count, item) = AMOUNT.matchEntire(line)?.destructured ?: return Goal(line, 0)
        return Goal(item, readCount(count) ?: return null)
    }

    /** A goal for the same item takes the place of the old one. */
    fun add(goal: Goal) {
        val old = all.indexOfFirst { it.item.equals(goal.item, ignoreCase = true) }
        set(if (old < 0) all + goal else all.toMutableList().apply { this[old] = goal })
    }

    fun remove(goal: Goal) = set(all - goal)

    /** It takes the place of a goal for the same item, too. */
    fun first(goal: Goal) = set(listOf(goal) + all.filter { !it.item.equals(goal.item, ignoreCase = true) })

    private fun set(goals: List<Goal>) {
        file.change {
            val list = JsonArray()
            for (goal in goals) {
                list.add(
                    JsonObject().apply {
                        addProperty("item", goal.item)
                        addProperty("amount", goal.amount)
                    },
                )
            }
            add(LIST, list)
        }
        changed.send(Unit)
    }

    /** The SkyBlock id; null while the item data is not there or has no such item. */
    fun id(goal: Goal) = SkyItems.catalog?.let { it.idOf(goal.item) ?: it.find(goal.item, 1).firstOrNull()?.id }

    /** What you own of it. Without the item data that is what you carry with that name. */
    fun have(goal: Goal): Long {
        id(goal)?.let { return Owned.count(it) }
        val inventory = Minecraft.getInstance().player?.inventory ?: return 0
        return (0 until 36)
            .map(inventory::getItem)
            .filter { it.plainName.contains(goal.item, ignoreCase = true) }
            .sumOf { it.count.toLong() }
    }

    private const val LIST = "goals"
    private val AMOUNT by HypixelValues.pattern("recipes.amount")
}
