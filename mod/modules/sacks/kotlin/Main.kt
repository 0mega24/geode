package dev.omega24.geode.module.sacks

import com.google.gson.JsonArray
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Stock
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Row
import dev.omega24.geode.hud.Rows
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft

/** What is in your sacks: some items on the HUD, and a screen to take out what you need. */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Sacks"
    override val help = "/geode pull takes items out; the ones you mark there stay on the HUD"

    override fun Scope.start() {
        val open by setting("key", "Key that opens the screen", "", Kind.Key)
        val next by setting("next", "Key that takes out the next item for your goal", "", Kind.Key)
        val low = setting("low", "Red when fewer than this are left", 64, Kind.Number(0..10_000))
        val card = Card { low.value }

        fun open(search: String) = Minecraft.getInstance().let {
            it.schedule { it.gui.setScreen(PullScreen(search)) }
        }
        Stock.changed.listen { card.read() }
        SkyItems.changed.listen { card.read() }
        Theme.changed.listen { card.read() }
        Favourites.changed = card::read
        var ticks = 0
        Incoming.tick.listen { if (++ticks % 20 == 0) card.fade() }
        Incoming.key.listen { key ->
            if (!Boards.place.inSkyBlock || key.isEmpty()) return@listen
            if (key == open) open("")
            if (key == next) Wish.goal(Goals.all.firstOrNull()).firstOrNull { it.fill > 0 }?.let { it.pull(it.fill) }
        }
        command("pull", "takes items out of your sacks; words behind it are searched") { words ->
            open(words)
            ""
        }
        show(card)
        card.read()
    }
}

/** Items that you marked, for each profile. */
internal object Favourites {
    private const val LIST = "items"
    private val file = ProfileFile("favourites.json")
    var changed: () -> Unit = {}

    val all: List<String> get() = file.json
        .getAsJsonArray(LIST)
        ?.map { it.asString }
        .orEmpty()

    fun turn(id: String) {
        val new = if (id in all) all - id else all + id
        file.change { add(LIST, JsonArray().apply { new.forEach(::add) }) }
        changed()
    }
}

private class Card(private val low: () -> Int) : HudPart("sacks", Zone.NOTES, 2) {
    private class Change(val count: Long, val until: Long)

    private var rows: Rows? = null
    private val last = HashMap<String, Long>()
    private val changes = HashMap<String, Change>()

    override val hasCard get() = true
    override val hasMenuChoice get() = true
    override val inMenus get() = false
    override val width get() = (rows?.width ?: 0) + 2 * SIDE
    override val height get() = (rows?.height ?: 0) + 2 * SIDE - 3
    override val visible get() = rows != null

    fun read() {
        val now = System.currentTimeMillis()
        val shown = Favourites.all.map { id ->
            val count = Sacks.count(id)
            val before = last[id]
            if (count != null) {
                if (before != null && before != count) changes[id] = Change(count - before, now + SHOWN)
                last[id] = count
            }
            val change = changes[id]?.takeIf { it.until > now }?.let {
                if (it.count > 0) "§a+${short(it.count.toDouble())} " else "§c${short(it.count.toDouble())} "
            }
            val color = if (count != null && count < low()) "§c" else "§f"
            val stack = SkyItems.stack(id)
            Row(
                "§7" + SkyItems.name(id),
                change.orEmpty() + color + (count?.let { short(it.toDouble()) } ?: "?"),
                icon = stack,
            )
        }
        rows = if (shown.isEmpty()) null else Rows(shown, Rows.wish(shown).coerceIn(NARROW, WIDE))
    }

    /** Takes away the changes that you have seen. */
    fun fade() {
        val now = System.currentTimeMillis()
        if (changes.values.removeIf { it.until <= now }) read()
    }

    override fun Canvas.draw() {
        if (card) tile(width, height)
        rows?.draw(this, SIDE, SIDE)
    }

    private companion object {
        const val SHOWN = 6_000L
        const val NARROW = 90
        const val WIDE = 158
        const val SIDE = 6
    }
}
