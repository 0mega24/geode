package dev.omega24.geode.module.sacks

import com.google.gson.JsonArray
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft

/** What is in your sacks: some items on the HUD, and a screen to take out what you need. */
class Main : Module() {
    override val page = SettingsPage.ITEMS
    override val title = "Sacks"
    override val help = "/geode pull"

    override fun Scope.start() {
        val open by setting("key", "Sacks key", "", Kind.Key)
        val next by setting("next", "Take out next goal item key", "", Kind.Key)
        val low = setting("low", "Low at", 64, Kind.Number(0..10_000))
        val card = Card { low.value }

        fun open(search: String) = Minecraft.getInstance().let {
            it.schedule { it.gui.setScreen(PullScreen(search)) }
        }
        StorageContents.changed.listen { card.read() }
        SkyItems.changed.listen { card.read() }
        Theme.changed.listen { card.read() }
        Favourites.changed = card::read
        var ticks = 0
        GameEvents.tick.listen { if (++ticks % 20 == 0) card.fade() }
        GameEvents.key.listen { key ->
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

private class Card(private val low: () -> Int) : ListPart("sacks", Zone.NOTES, 2) {
    override val comes get() = super.comes + (Style.NUMBERS to "short")

    private class Change(val count: Long, val until: Long)

    override var lines = emptyList<CardRow>()
        private set
    private val last = HashMap<String, Long>()
    private val changes = HashMap<String, Change>()

    override val hasMenuChoice get() = true
    override val inMenus get() = false

    fun read() {
        val now = Dates.now()
        val shown = Favourites.all.map { id ->
            val count = Sacks.count(id)
            val before = last[id]
            if (count != null) {
                if (before != null && before != count) changes[id] = Change(count - before, now + SHOWN)
                last[id] = count
            }
            val change = changes[id]?.takeIf { it.until > now }?.let {
                "${if (it.count > 0) "§a+" else "§c"}${look.number(it.count.toDouble())} "
            }
            val color = if (count != null && count < low()) "§c" else "§f"
            val stack = SkyItems.stack(id)
            CardRow(
                "§7" + SkyItems.name(id),
                change.orEmpty() + color +
                    (count?.let { (if (Sacks.isAbout(id)) "~" else "") + look.number(it.toDouble()) } ?: "?"),
                icon = stack,
            )
        }
        lines = shown
    }

    /** Takes away the changes that you have seen. */
    fun fade() {
        val now = Dates.now()
        if (changes.values.removeIf { it.until <= now }) read()
    }

    private companion object {
        const val SHOWN = 6_000L
    }
}
