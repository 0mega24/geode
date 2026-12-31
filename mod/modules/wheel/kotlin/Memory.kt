package dev.omega24.geode.module.wheel

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.SavedItems
import dev.omega24.geode.game.Warps
import dev.omega24.geode.game.plain
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemLore

/** Something that one of the menus lists. [name] is as it stands there. */
class Seen(val name: String, val note: String, val page: Int, val icon: ItemStack)

/** The pets and loadouts of your profile, from the last time that you had their menus open, and what you pick often. */
class Memory {
    private val file = ProfileFile("wheel.json")
    private var readFrom: Any? = null
    private val seen = HashMap<String, List<Seen>>()

    fun of(kind: Kind): List<Seen> {
        if (readFrom !== file.json) {
            readFrom = file.json
            seen.clear()
        }
        return seen.getOrPut(kind.id) {
            file.json[kind.id]?.asJsonArray?.toList().orEmpty().map { it.asJsonObject }.map {
                Seen(it["name"].asString, it["note"].asString, it["page"].asInt, SavedItems.read(it["item"]))
            }
        }
    }

    /** The [most] that you use most, in the order of the menu, so each keeps its place while you learn it. */
    fun often(kind: Kind, most: Int) = often(of(kind), most) { uses(kind.id, it.name) }

    fun uses(kind: String, name: String) = file.json[USES]
        ?.asJsonObject
        ?.get("$kind $name")
        ?.asInt ?: 0

    fun use(kind: String, name: String) = file.change {
        val uses = getAsJsonObject(USES) ?: JsonObject().also { add(USES, it) }
        uses.addProperty("$kind $name", uses(kind, name) + 1)
    }

    fun read(menu: FilledMenu) {
        val kind = Kind.entries.firstOrNull { it.title.matches(menu.title) } ?: return
        val page = page(menu.title)
        val new = menu.slots.mapIndexedNotNull { slot, stack ->
            if (stack.isEmpty) return@mapIndexedNotNull null
            val lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().map { it.plain }
            kind.note(slot, stack.hoverName.plain, lore)?.let { note ->
                // The lore of a pet is longer than all the rest, and no icon shows it.
                Seen(stack.hoverName.plain, note, page, stack.copy().apply { remove(DataComponents.LORE) })
            }
        }
        val old = of(kind)
        if (old.filter { it.page == page }.map { it.name to it.note } == new.map { it.name to it.note }) return
        val all = (old.filter { it.page != page } + new).sortedBy { it.page }
        file.change {
            add(
                kind.id,
                JsonArray().apply {
                    for (one in all) {
                        add(
                            JsonObject().apply {
                                addProperty("name", one.name)
                                addProperty("note", one.note)
                                addProperty("page", one.page)
                                add("item", SavedItems.write(one.icon))
                            },
                        )
                    }
                },
            )
        }
        seen[kind.id] = all
    }

    fun readWarps(menu: FilledMenu) {
        if (!Warps.isMenu(menu.title)) return
        val new = menu.slots.mapNotNull { stack ->
            Warps.read(stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().map { it.plain })
        }
        val locks = file.json[LOCKS]?.asJsonObject ?: JsonObject()
        if (new.all { (warp, lock) -> locks[warp]?.asString.orEmpty() == lock }) return
        new.forEach { (warp, lock) -> if (lock.isEmpty()) locks.remove(warp) else locks.addProperty(warp, lock) }
        file.change { add(LOCKS, locks) }
    }

    /** What you still need for the warp; empty when you have it, or never looked. */
    fun lock(warp: String) = file.json[LOCKS]
        ?.asJsonObject
        ?.get(warp)
        ?.asString
        .orEmpty()

    /** The menus that a wheel can stand for. */
    enum class Kind(val id: String, val command: String, title: HypixelValues.Live<Regex>) {
        PETS("pets", "/pets", HypixelValues.pattern("menus.pets")) {
            override fun note(slot: Int, name: String, lore: List<String>) =
                LEVEL.find(name)?.let { "Level ${it.groupValues[1]}" }
        },
        LOADOUTS("loadouts", "/loadout", HypixelValues.pattern("menus.loadouts")) {
            override fun note(slot: Int, name: String, lore: List<String>): String? {
                if (slot % 9 !in 5..7 || slot / 9 !in 1..4 || lore.none { it.startsWith("Helmet: ") }) return null
                if (lore.any { it.startsWith("You must customize") }) return null

                fun of(what: String) = lore
                    .firstOrNull { it.startsWith("$what: ") }
                    ?.substringAfter(": ")
                    ?.takeIf { it != "None" }
                return listOfNotNull(
                    of("Pet")?.replace(LEVEL, "")?.removeSuffix(" ✦"),
                    of("HOTM")?.replace("Heart of the Mountain", "HotM"),
                    of("HOTF")?.replace("Heart of the Forest", "HotF"),
                ).joinToString(", ")
            }
        }, ;

        val title by title

        /** A line about it, or null when the slot holds something else. */
        abstract fun note(slot: Int, name: String, lore: List<String>): String?

        /** Without what the note says already. */
        fun short(name: String) = name.replace(LEVEL, "").removeSuffix(" ✦")
    }

    companion object {
        private const val USES = "uses"
        private const val LOCKS = "locks"
        private val LEVEL = Regex("""^\[Lvl (\d+)] """)
        private val PAGE = Regex("""^\((\d+)/\d+\)""")

        fun page(title: String) = PAGE
            .find(title)
            ?.groupValues
            ?.get(1)
            ?.toInt() ?: 1

        fun <T> often(all: List<T>, most: Int, uses: (T) -> Int): List<T> {
            val best = all.indices.sortedByDescending { uses(all[it]) }.take(most)
            return best.sorted().map(all::get)
        }
    }
}
