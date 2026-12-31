package dev.omega24.geode.module.puzzles

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.WorldDrawing.scenery
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** What the two riddles of the Dwarven Mines mean. You bring the item and hit the block. */
class Main : Module() {
    override val page = SettingsPage.MINING
    override val title = "Fetchur and Puzzler"

    override fun Scope.start() {
        val fetchur by switch("fetchur", "Fetchur")
        val puzzler by switch("puzzler", "Puzzler")
        var block: BlockPos? = null

        Chats.heard.listen { message ->
            val line = message.plain
            // Behind his own line, which comes after this.
            if (fetchur) {
                Riddle.read(line)?.let { riddle ->
                    Minecraft.getInstance().schedule { Chats.tell(riddle.answer(riddle.ids.sumOf(Owned::count))) }
                }
            }
            if (puzzler && line.startsWith("[NPC] Puzzler: ")) {
                // Any other line of his means that it is over.
                block = Arrows.read(line)
            }
        }
        GameEvents.world.listen { block = null }
        scenery {
            block?.let {
                // Pink, because the floor there is yellow planks. It stands out of the block, or the floor would hide it.
                box(AABB(it).inflate(0.02), Theme.pink, width = 5f, fill = 0.45f)
                text("Mine this block", Vec3.atCenterOf(it).add(0.0, 1.0, 0.0))
            }
        }
    }
}

/** The words of Fetchur; the table is from Skyblocker (LGPL-3.0), the counts from SkyblockAddons (LGPL-3.0). */
class Riddle(private val words: String, private val count: Int, private val name: String, vararg val ids: String) {
    fun answer(owned: Long): String {
        val own = if (ids.isEmpty()) {
            ""
        } else if (owned >= count) {
            " §7you have §a$owned"
        } else {
            " §7you have §c$owned"
        }
        return "§eFetchur §7wants §f$count $name$own"
    }

    companion object {
        private val LINE by HypixelValues.pattern("mining.fetchur")
        private val ALL = listOf(
            Riddle("yellow and see through", 20, "Yellow Stained Glass", "STAINED_GLASS-4", "YELLOW_STAINED_GLASS"),
            Riddle("circular and sometimes moves", 1, "Compass", "COMPASS"),
            Riddle("expensive minerals", 20, "Mithril", "MITHRIL_ORE"),
            Riddle("useful during celebrations", 1, "Firework Rocket", "FIREWORK"),
            Riddle(
                "hot and gives energy",
                1,
                "Coffee (cheap, decent or black)",
                "CHEAP_COFFEE",
                "DECENT_COFFEE",
                "BLACK_COFFEE",
            ),
            Riddle("tall and can be opened", 1, "Door, wood or iron"),
            Riddle("brown and fluffy", 3, "Rabbit's Foot", "RABBIT_FOOT"),
            Riddle("explosive but more than usual", 1, "Superboom TNT", "SUPERBOOM_TNT"),
            Riddle("wearable and grows", 1, "Pumpkin", "PUMPKIN"),
            Riddle("shiny and makes sparks", 1, "Flint and Steel", "FLINT_AND_STEEL"),
            Riddle("green and some dudes trade stuff for it", 50, "Emerald", "EMERALD"),
            Riddle("red and soft", 50, "Red Wool", "WOOL-14", "RED_WOOL"),
        )

        fun read(line: String): Riddle? {
            val words = LINE.find(line)?.groupValues?.get(1) ?: return null
            return ALL.firstOrNull { it.words.equals(words, ignoreCase = true) }
        }
    }
}

/** Puzzler's ten arrows, from the block in front of him; the start is from Skyblocker (LGPL-3.0). */
object Arrows {
    private val LINE by HypixelValues.pattern("mining.puzzler")

    fun read(line: String): BlockPos? {
        val arrows = LINE.find(line.trim())?.groupValues?.get(1) ?: return null
        return BlockPos(
            181 + arrows.count { it == '◀' } - arrows.count { it == '▶' },
            195,
            135 + arrows.count { it == '▲' } - arrows.count { it == '▼' },
        )
    }
}
