package dev.omega24.geode.module.highlights

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Bodies
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Mobs.mobs
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Entity

/** A line around mobs that matter. Only around those that you can see: it is never a view through walls. */
class Main : Module() {
    override val page = Page.LOOK
    override val title = "Highlights"
    override val help = "A line or a body colour for your slayer boss, starred mobs, keys and names you choose"
    override val onByDefault get() = false

    override fun Scope.start() {
        val line by switch("line", "A line around them")
        val body by setting("body", "Colour of the body", "own", Kind.Choice(DETAIL.keys.toList())) {
            Bodies.detail = DETAIL.getValue(it)
        }
        Bodies.detail = DETAIL.getValue(body)
        val boss by setting("boss", "Your slayer boss", "pink", COLOR)
        val mini by setting("mini", "Slayer minibosses", "aqua", COLOR)
        val starred by setting("starred", "Starred mobs in dungeons", "yellow", COLOR)
        val keys by setting("keys", "Wither and blood keys", "red", COLOR)
        var own = emptyMap<String, Int>()
        val list by setting("names", "More: name, then colour", "", Kind.Text) { own = read(it) }
        own = read(list)
        var lit = emptyMap<Int, Int>()

        fun add(to: MutableMap<Int, Int>, entity: Entity, color: String) {
            val argb = color(color) ?: return
            if (Mobs.canSee(entity)) to[entity.id] = argb
        }
        mobs {
            val now = HashMap<Int, Int>()
            for (mob in Mobs.all) {
                if (mob.name in MINIBOSSES) add(now, mob.entity, mini)
                if ("✯" in mob.text) add(now, mob.entity, starred)
                // Last, because what you wrote yourself counts most.
                own.entries.firstOrNull { it.key in mob.name.lowercase() }?.let {
                    if (Mobs.canSee(mob.entity)) now[mob.entity.id] = it.value
                }
            }
            val me = Minecraft.getInstance().user.name
            for ((stand, text) in Mobs.stands) {
                val plain = text.replace(CODE, "")
                // The head with the key is the stand itself.
                if (plain == "Wither Key" || plain == "Blood Key") add(now, stand, keys)
                // The boss, its health, its timer and its owner stand in this order.
                if (plain == "Spawned by: $me") Mobs.under(stand, 3)?.let { add(now, it, boss) }
            }
            lit = now
        }

        fun now(entity: Entity) = lit[entity.id]?.let { if (it == RAINBOW) Theme.rainbow() else it } ?: 0
        look(Look::glow) { if (line) now(it) else 0 }
        look(Bodies::color) { if (body == "own") 0 else now(it) }
    }

    private companion object {
        /** Not a colour that anyone would write. */
        const val RAINBOW = 1
        val COLOR = Kind.Choice(Theme.names + "rainbow" + "off")

        /** How much of the light and shade of the mob stays. */
        val DETAIL = linkedMapOf("own" to 1f, "soft" to 0.55f, "flat" to 0.12f)

        fun color(name: String) = if (name == "rainbow") RAINBOW else Theme.named(name)

        val CODE = Regex("§.")

        /** From SlayerType of Skyblocker (LGPL-3.0). */
        val MINIBOSSES = setOf(
            "Revenant Sycophant",
            "Revenant Champion",
            "Deformed Revenant",
            "Atoned Champion",
            "Atoned Revenant",
            "Tarantula Vermin",
            "Tarantula Beast",
            "Mutant Tarantula",
            "Primordial Jockey",
            "Primordial Viscount",
            "Pack Enforcer",
            "Sven Follower",
            "Sven Alpha",
            "Voidling Devotee",
            "Voidling Radical",
            "Voidcrazed Maniac",
            "Flare Demon",
            "Kindleheart Demon",
            "Burningsoul Demon",
        )

        /** `zealot aqua, ghost #FF88CC`; without a colour it is pink. */
        fun read(text: String) = text
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .associate { part ->
                val color = color(part.substringAfterLast(' '))
                val name = if (color == null) part else part.substringBeforeLast(' ')
                name.lowercase() to (color ?: Theme.pink)
            }
    }
}
