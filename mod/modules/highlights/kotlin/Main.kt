package dev.omega24.geode.module.highlights

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.VANILLA
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.BlockLooks
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Commissions
import dev.omega24.geode.game.Corpse
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Mobs.mobs
import dev.omega24.geode.game.TintedMobs
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.game.WorldDrawing.scenery
import dev.omega24.geode.game.WorldRenderTweaks.RAINBOW
import dev.omega24.geode.game.WorldRenderTweaks.glow
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.game.skyId
import dev.omega24.geode.hud.Theme
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.animal.golem.IronGolem
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.item.DyeColor
import net.minecraft.world.phys.Vec3

/** A line around mobs and blocks that matter. Only around those that you can see: it is never a view through walls. */
class Main : Module() {
    override val title = "Highlights"
    override val onByDefault get() = false

    override fun Scope.start() {
        val line by switch("line", "Outline")
        val body by setting("body", "Fill", VANILLA, Kind.Choice(DETAIL.keys.toList(), mapOf("own" to VANILLA))) {
            TintedMobs.detail = DETAIL.getValue(it)
        }
        TintedMobs.detail = DETAIL.getValue(body)
        val boss by setting("boss", "Your slayer boss", "pink", COLOR)
        val mini by setting("mini", "Slayer minibosses", "aqua", COLOR)
        val starred by setting("starred", "Starred mobs in dungeons", "yellow", COLOR)
        val keys by setting("keys", "Wither and blood keys", "red", COLOR)
        val automatons by setting("automatons", "Automatons", "yellow", COLOR)
        val tasks by setting("tasks", "Mobs of your commissions", "green", COLOR)
        val titanium by setting("titanium", "Titanium", "off", COLOR)
        val mushrooms by setting("mushrooms", "Glowing mushrooms", "yellow", COLOR)
        val treasures by setting("treasures", "Frozen treasure", "aqua", COLOR)
        val corpses by setting("corpses", "Mineshaft corpses", "aqua", COLOR)
        val corpseMarks by switch("corpseMarks", "Mark the corpses that you have seen")
        val carpets by switch("carpets", "Carpets in mithril")
        val recolor = ores()
        val finds = Finds()
        val seen = Corpses()
        waypoints { if (corpseMarks && corpses != "off") seen.marks else emptyList() }
        Chats.heard.listen { heard ->
            Minecraft.getInstance().player?.let { seen.hear(heard.plain, it.blockPosition()) }
        }

        fun color(what: Finds.What) = when (what) {
            Finds.What.TITANIUM -> color(titanium)
            Finds.What.MUSHROOM -> color(mushrooms)
            Finds.What.TREASURE -> color(treasures)
            Finds.What.CARPET -> Theme.quiet.takeIf { carpets }
        }
        GameEvents.packet.listen(finds::hear)
        GameEvents.world.listen {
            finds.clear()
            seen.clear()
        }
        command("finds", "how many rare blocks you see now") { "${finds.seen.size}" }
        var ticks = 0
        GameEvents.tick.listen {
            if (++ticks % EVERY != 0) return@listen
            recolor()
            finds.look(it) { what -> color(what) != null }
        }
        scenery {
            for ((what, area) in finds.areas) {
                val color = color(what)?.let { if (it == RAINBOW) Theme.rainbow() else it } ?: continue
                if (what != Finds.What.CARPET) {
                    area(area, color, 2f, FILL)
                    continue
                }
                // Grey over the colour of the ore, and crossed out.
                area(area, color, 0f, WASHED)
                for (pos in finds.seen.filterValues { it == what }.keys) cross(pos, color)
            }
        }
        var own: Map<String, Int>
        val list by setting("names", "More mobs", "", MOBS) { own = read(it) }
        own = read(list)
        val lit = Int2IntOpenHashMap()
        val outlined = Int2IntOpenHashMap()

        fun add(entity: Entity, color: String) {
            val argb = color(color) ?: return
            if (Mobs.canSee(entity)) lit.put(entity.id, argb)
        }
        mobs {
            lit.clear()
            val open = if (tasks == "off") emptyList() else Commissions.open()
            for (mob in Mobs.all) {
                if (open.any { Tasks.isFor(it.name, mob.name) }) add(mob.entity, tasks)
                if (mob.name in MINIBOSSES) add(mob.entity, mini)
                if (STARRED.containsMatchIn(mob.text)) add(mob.entity, starred)
                // Last, because what you wrote yourself counts most.
                own.entries.firstOrNull { it.key in mob.name.lowercase() }?.let {
                    if (Mobs.canSee(mob.entity)) lit.put(mob.entity.id, it.value)
                }
            }
            val me = Minecraft.getInstance().user.name
            for ((stand, text) in Mobs.stands) {
                val plain = text.replace(CODE, "")
                // The head with the key is the stand itself.
                if (plain == "Wither Key" || plain == "Blood Key") add(stand, keys)
                // The boss, its health, its timer and its owner stand in this order.
                if (plain == "Spawned by: $me") Mobs.under(stand, 3)?.let { add(it, boss) }
            }
            if (Boards.place.island == "Crystal Hollows") golems().forEach { add(it, automatons) }
            if (Boards.place.island == "Mineshaft") corpses(seen, corpses).forEach { add(it, corpses) }
            outlined.clear()
            if (line) outlined.putAll(lit)
        }

        fun now(entity: Entity) = lit.get(entity.id).let { if (it == RAINBOW) Theme.rainbow() else it }
        glow(outlined)
        look(TintedMobs::color) { if (body == VANILLA) 0 else now(it) }
    }

    /** What is to be done twice a second. */
    private fun Scope.ores(): () -> Unit {
        val blocks by setting("blocks", "Blocks of your commissions", "off", BLOCKS)
        val dye by setting("blockColor", "Color of these blocks", DyeColor.PINK.serializedName, DYES)
        val plain by setting("plain", "True colors of blocks key", "", Kind.Key)
        var isPlain = false
        GameEvents.key.listen { if (it == plain) isPlain = !isPlain }
        onStop { BlockLooks.show(emptyMap()) }
        var before: Any? = null
        return {
            val place = Boards.place
            val open = if (blocks == "off" || isPlain) emptyList() else Commissions.open()
            val wanted = open.mapNotNull { Ores.wanted(it.name, place.area) }.toSet()
            val now = listOf(wanted, place, dye, blocks)
            if (now != before) {
                before = now
                val color = DyeColor.entries.first { it.serializedName == dye }
                BlockLooks.show(Ores.looks(wanted, place, color, blocks == GRAY))
            }
        }
    }

    private fun Brush.cross(carpet: BlockPos, color: Int) {
        val corner = Vec3.atLowerCornerOf(carpet).add(0.0, CARPET, 0.0)
        for ((from, to) in listOf(EDGE to 1 - EDGE, 1 - EDGE to EDGE)) {
            line(corner.add(from, 0.0, EDGE), corner.add(to, 0.0, 1 - EDGE), color, 2f)
        }
    }

    /** Every iron golem there is one, also before its name arrives. */
    private fun golems() = Minecraft
        .getInstance()
        .level
        ?.entitiesForRendering()
        ?.filterIsInstance<IronGolem>()
        .orEmpty()

    private fun helmet(stand: ArmorStand) = stand.getItemBySlot(EquipmentSlot.HEAD).skyId

    /** Those that you did not open yet. */
    private fun corpses(seen: Corpses, color: String): List<ArmorStand> {
        val level = Minecraft.getInstance().level ?: return emptyList()
        val argb = color(color)?.takeIf { it != RAINBOW } ?: Theme.aqua
        val all =
            level.entitiesForRendering().filterIsInstance<ArmorStand>().filter { Corpse.wearing(helmet(it)) != null }
        for (stand in all) seen.look(stand.blockPosition(), helmet(stand), Mobs.canSee(stand), argb)
        return all.filterNot { seen.isOpened(it.blockPosition()) }
    }

    private companion object {
        /** With its health behind it, so that the number of a hit is none. As in Highlight of Odin (BSD-3). */
        val STARRED by HypixelValues.pattern("mobs.starred")

        /** Ticks from one look for blocks to the next. */
        const val EVERY = 10
        const val FILL = 0.15f

        /** How grey a carpet gets, how high its top is, and how far the cross stays from its edge. */
        const val WASHED = 0.55f
        const val CARPET = 0.07
        const val EDGE = 0.15
        const val GRAY = "color, others gray"
        val BLOCKS = Kind.Choice(listOf("off", "color", GRAY))
        val DYES = Kind.Choice(DyeColor.entries.map { it.serializedName }.filter { "gray" !in it })
        val COLOR = Kind.Choice(Theme.names + "rainbow" + "off")
        val MOBS = ListSetting("Add a mob", Kind.Choice(Theme.names + "rainbow") { Theme.named(it) != null }, "pink")

        /** How much of the light and shade of the mob stays. */
        val DETAIL = linkedMapOf(VANILLA to 1f, "soft" to 0.55f, "flat" to 0.12f)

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
