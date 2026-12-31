package dev.omega24.geode.module.timers

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Countdowns
import dev.omega24.geode.game.Due
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.Weight
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.ChatLines
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Thing
import dev.omega24.geode.hud.show
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.protocol.game.ClientboundTabListPacket

/** Fills the list of what is due, and tells you when it is time. */
class Main : Module() {
    override val title = "Timers"
    override val help = "/geode timer 30m Tea"

    private class Told(val weight: () -> String, val lead: () -> Long = { 0 })

    /** The daily quests that you can still do, as far as the tab list has told. */
    private var open = emptyList<String>()
    private val kinds = HashMap<String, Told>()

    override fun Scope.start() {
        val own by setting("own", "Your timers", Weight.BIG.word, Weight.KIND)
        val forge by setting("forge", "Forge ready", Weight.SMALL.word, Weight.KIND)
        val cakes by setting("cakes", "Century Cakes run out", Weight.SMALL.word, Weight.KIND)
        val minions by setting("minions", "Minions", Weight.SMALL.word, Weight.KIND)
        val hours by setting("hours", "Minion check after", 12, Kind.Number(2..72, 2, " h"))
        val full by setting(
            Minions.FULL,
            "A minion is full. It learns the time from two looks",
            Weight.SMALL.word,
            Weight.KIND,
        )
        val part by setting("fill", "Minion full at", 90, Kind.Number(30..100, 10, " %"))
        val upgrade by setting(
            Minions.UPGRADE,
            "You have what a minion needs for its next tier",
            Weight.SMALL.word,
            Weight.KIND,
        )
        val buffs by setting("buffs", "God Potion and Booster Cookie", Weight.SMALL.word, Weight.KIND)
        val effects by setting("effects", "Other effects run out", Weight.SMALL.word, Weight.KIND)
        val daily by setting("daily", "Daily quest ready", Weight.SMALL.word, Weight.KIND)
        val mining by setting("mining", "Mining event ends", Weight.SMALL.word, Weight.KIND)
        val seconds by setting("seconds", "Mining event: warn before end", 30, Kind.Number(10..120, 10, " s"))
        val minutes by setting("minutes", "Events: warn before start", 5, Kind.Number(0..30, 1, " min"))
        val next by setting("next", "Next timers on the screen (0 = none)", 0, Kind.Number(0..8))
        val events = Event.entries.associateWith { setting(it.key, it.title, it.weight.word, Weight.KIND) }
        var isFresh = false
        GameEvents.world.listen { isFresh = false }
        GameEvents.packet.listen { packet ->
            if (packet !is ClientboundTabListPacket || !Boards.place.inSkyBlock) return@listen
            val on = Buffs.read(packet.footer().string, Dates.now(), Countdowns::find)
            listOf(Buffs.POTION, Buffs.COOKIE).filter { id -> on.none { it.id == id } }.forEach(Countdowns::remove)
            on.forEach(Countdowns::put)
            Effects.put(packet.footer().string.lines())
            isFresh = true
        }
        kinds.clear()
        kinds[OWN] = Told({ own })
        kinds[Forge.KIND] = Told({ forge })
        kinds[CAKES] = Told({ cakes })
        kinds[MINIONS] = Told({ minions })
        kinds[Minions.FULL] = Told({ full })
        kinds[Minions.UPGRADE] = Told({ upgrade })
        kinds[Buffs.COOKIE] = Told({ buffs }) { DAY }
        // Its time stands still while you are away, so only what the server says now counts.
        kinds[Buffs.POTION] = Told({ buffs }) { if (isFresh) MEAL else -DAY * 365 }
        kinds[Effects.KIND] = Told({ effects }) { EFFECT_ENDS }
        kinds[Daily.KIND] = Told({ daily })
        kinds[MINING] = Told({ mining }) { seconds * 1000L }
        for ((event, weight) in events) kinds[event.key] = Told({ weight.value }) { minutes * 60_000L }

        val placed = Minions { part / 100.0 }
        placed.start(this)
        Effects.start(this)
        val soon = Soon()
        show(soon)

        fun showNext() = soon.set(if (next > 0) Soon.of(Countdowns.all, Dates.now(), next) else emptyList())
        var isFirst = true
        var ticks = 0
        GameEvents.tick.listen {
            if (++ticks % 20 != 0 || !Boards.place.inSkyBlock) return@listen
            val now = Dates.now()
            Effects.clear { due -> isFirst || due.at <= now }
            isFirst = false
            showNext()
            placed.check(now)
            tell(Countdowns.take(now) { due -> kinds[due.kind]?.lead?.invoke() ?: 0 }, now)
            for ((event, weight) in events) {
                if (weight.value == Weight.OFF.word) {
                    Countdowns.remove(event.key)
                } else if ((Countdowns.find(event.key)?.at ?: 0) <= now) {
                    Countdowns.put(Due(event.key, event.title, event.next(now), event.command))
                }
            }
            // The whole minute is enough, so the file is not written each second.
            if (Boards.place.island == "Private Island") {
                Countdowns.put(Due(MINIONS, "Your minions", (now / 60_000 + hours * 60) * 60_000, HOME))
            }
        }
        ScreenTextReader.tabRead.listen { tab ->
            open = tab.section("Daily Quests")?.let { list ->
                val read = Daily.read(list.lines, Dates.now(), Countdowns::find)
                read.waiting.forEach(Countdowns::put)
                read.open
            } ?: open
        }
        ScreenTextReader.tabRead.listen { tab ->
            val lines = tab.section("Forges")?.lines ?: return@listen
            val seen = Forge.read(lines, Dates.now(), Countdowns::find)
            for (due in Countdowns.all) {
                if (due.kind == Forge.KIND &&
                    seen.none { it.id == due.id }
                ) {
                    Countdowns.remove(due.id)
                }
            }
            seen.forEach(Countdowns::put)
        }
        Chats.heard.listen { read(it.plain, Dates.now()) }
        Theme.changed.listen {
            soon.set(emptyList())
            showNext()
        }
        command("timer", "what is due; 30m Tea starts your own, stop Tea ends it", ::next) { run(it) }
    }

    private fun read(line: String, now: Long) {
        if (CAKE.containsMatchIn(line)) {
            // All cakes of one meal end together, and the first of them is the one that counts.
            val at = now + CAKE_LASTS
            if ((Countdowns.find(CAKES)?.at ?: 0) < at - MEAL) Countdowns.put(Due(CAKES, "Century Cakes", at))
        }
        Done.read(line, now, Countdowns::find)?.let(Countdowns::put)
        ACTIVE.find(line)?.destructured?.let { (name, minutes) ->
            val command = "/tptodonexpresso".takeIf { name == "Mithril Gourmand" }
            Countdowns.put(Due(MINING, name, now + minutes.toLong() * 60_000, command))
        }
    }

    /** Forge and minions are one message each, however many are ready. All others are one line for the same thing. */
    private fun tell(due: List<Due>, now: Long) {
        val wanted = due.filter { weight(it.kind) != Weight.OFF }
        for (one in due) if (one.kind !in LASTING && (one.at <= now || one.kind !in EVENTS)) Countdowns.remove(one.id)
        if (wanted.any { it.kind == Forge.KIND }) forge(now)
        wanted.filter { it.kind in MINION_KINDS }.maxOfOrNull { weight(it.kind) }?.let { minions(it, now) }
        val others = wanted.filter { it.kind != Forge.KIND && it.kind !in MINION_KINDS }
        for (same in others.groupBy { it.kind to it.name }.values) {
            // An event that began while you were away is over or known.
            if (same[0].kind in EVENTS && now - same[0].at > LATE) continue
            val text = text(same[0], now) + if (same.size > 1) " §7x${same.size}" else ""
            Alerts.raise(text, weight(same[0].kind))
            same[0].command?.let { say(same[0].kind, Theme.paint(text), it) }
        }
    }

    private fun weight(kind: String) = Weight.of(kinds[kind]?.weight?.invoke() ?: Weight.SMALL.word)

    private fun forge(now: Long) {
        val all = Countdowns.all.filter { it.kind == Forge.KIND }
        val ready = all.filter { it.at <= now }
        val share = "${ready.size}/${all.size}"
        Alerts.raise("§aForge ready §f$share", weight(Forge.KIND))
        val line = ChatLine(About.FORGE, "Forge ready $share", counted(ready))
        say(Forge.KIND, line.component(), ready.firstNotNullOfOrNull { it.command } ?: return, line.rest)
    }

    private fun minions(weight: Weight, now: Long) {
        val full = Countdowns.all.filter { it.kind == Minions.FULL && it.at <= now }
        val head = "Check on your minions"
        Alerts.raise("§e$head", weight)
        val line = if (full.isEmpty()) {
            ChatLine(About.TO_DO, head)
        } else {
            ChatLine(About.MINION, "Minion", counted(full), apart = true)
        }
        say(MINIONS, line.component(), HOME, line.rest)
    }

    private fun counted(due: List<Due>) = due.groupingBy { it.name }.eachCount().map { (name, count) ->
        Thing(name.replace(" Minion", ""), count = count.toLong())
    }

    /** The whole message is the button. The new one takes the place of the one before about the same thing. */
    private fun say(kind: String, text: Component, command: String, rest: String = "") {
        val message = text.copy().withStyle {
            it
                .withClickEvent(ClickEvent.RunCommand(command))
                .withHoverEvent(HoverEvent.ShowText(Theme.paint("$rest\n§fClick: $command".trim())))
        }
        ChatLines.put("timers.$kind", message)
        Chats.tell(message)
    }

    private fun text(due: Due, now: Long): String {
        val left = Times.write((due.at - now + 999) / 1000 * 1000)
        return when (due.kind) {
            CAKES -> "§d${due.name} §eran out"
            Minions.UPGRADE -> "§e${due.name}§f: you have what the next tier needs"
            MINING, Buffs.POTION, Buffs.COOKIE, Effects.KIND -> "§b${due.name} §eends in $left"
            Daily.KIND -> "§b${due.name} §eis open again"
            in EVENTS -> if (due.at > now) "§b${due.name} §ein $left" else "§b${due.name} §enow"
            else -> "§e${due.name}"
        }
    }

    private fun next(typed: List<String>) = when (typed.firstOrNull()) {
        null -> listOf("stop", "5m", "30m", "1h")
        "stop" -> Countdowns.all.filter { it.kind == OWN && typed.size == 1 }.map { it.name }
        else -> emptyList()
    }

    private fun run(line: String): String {
        val now = Dates.now()
        if (line.isEmpty()) return list(now)
        if (line.substringBefore(' ') == "stop") {
            val name = line.substringAfter(' ', "").trim()
            val due = Countdowns.all.firstOrNull { it.kind == OWN && it.name.equals(name, ignoreCase = true) }
                ?: return "§cNo timer $name of yours"
            Countdowns.remove(due.id)
            return "§f${due.name} §7is off"
        }
        val (time, name) = START.matchEntire(line)?.destructured ?: return "§cSuch as: /geode timer 30m Tea"
        val length = Times.read(time)?.takeIf { it in 1000..LONGEST } ?: return "§cFrom 1s to 30d"
        val title = name.trim().ifEmpty { "Timer of $time" }
        Countdowns.put(Due("$OWN.${title.lowercase()}", title, now + length))
        return "§f$title §7in ${Times.write(length)}"
    }

    private fun list(now: Long): String {
        val due = Countdowns.all.filter { it.at > now || it.kind in LASTING }
        val today = if (open.isEmpty()) "" else "\n§7Open today: §f${open.joinToString()}"
        if (due.isEmpty()) return today.trim().ifEmpty { NOTHING }
        return due
            .groupBy { Triple(it.kind, it.name, if (it.at > now) Times.write(it.at - now) else "ready") }
            .entries
            .joinToString("\n") { (what, same) ->
                val (kind, name, left) = what
                val count = if (same.size > 1) " x${same.size}" else ""
                "§b$left §f$name$count" + if (kind in LASTING) " §8$kind" else ""
            } + today
    }

    private companion object {
        const val NOTHING = "§7Nothing is due. §f/geode timer 30m Tea§7 starts one"
        const val OWN = "own"
        const val CAKES = "cakes"
        const val MINIONS = "minions"
        const val MINING = "mining"
        const val HOME = "/warp home"
        val MINION_KINDS = setOf(MINIONS, Minions.FULL)

        /** They stay in the list until you have done something about it. */
        val LASTING = setOf(Forge.KIND, Minions.FULL, Minions.UPGRADE, Buffs.POTION, Buffs.COOKIE, Effects.KIND)
        val EVENTS = Event.entries.map { it.key }.toSet()

        // NotEnoughUpdates (LGPL-3.0), TimersOverlay.
        val CAKE by HypixelValues.pattern("timers.cake")
        val ACTIVE by HypixelValues.pattern("timers.festival")
        val START = Regex("""((?:\d+ ?[dhms]\s*)+)(?:\s(.*)|$)""", RegexOption.IGNORE_CASE)
        const val CAKE_LASTS = 48 * 3_600_000L
        const val MEAL = 600_000L
        const val DAY = 86_400_000L
        const val LATE = 60_000L
        const val EFFECT_ENDS = 30_000L
        const val LONGEST = 30 * 86_400_000L
    }
}
