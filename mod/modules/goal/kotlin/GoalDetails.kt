package dev.omega24.geode.module.goal

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.MissingIngredients
import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.DungeonRuns
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.GoalKind
import dev.omega24.geode.game.GoalSource
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Icons
import dev.omega24.geode.game.MenuCounts
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.Procs
import dev.omega24.geode.game.Progress
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.SeenCounts
import dev.omega24.geode.game.Slayers
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.PageTip
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.bar
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.picture
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

internal fun picture(goal: Goal): ItemStack = when (goal.kind) {
    GoalKind.COINS -> ItemStack(Items.GOLD_INGOT)
    GoalKind.POWDER -> Cards.powderIcon(goal.item)
    GoalKind.COMMISSIONS -> Icons.of("hotm")
    GoalKind.RUNS -> run(goal.item)
    GoalKind.SKILL -> Icons.counted(goal.item) ?: Icons.of("skills")
    GoalKind.DUNGEON -> Icons.counted(goal.item) ?: dungeon()
    GoalKind.SLAYER, GoalKind.SLAYER_BOSS -> Slayers.of(goal.item)?.let { Icons.counted(it.name) } ?: Icons.of("skills")
    GoalKind.LEVEL, GoalKind.PROGRESS -> Icons.counted(goal.item) ?: Icons.of("levels")
    GoalKind.BESTIARY -> ItemStack(Items.ENDER_EYE)
    GoalKind.TROPHY_FISH -> named("${goal.item.substringAfter(' ')} BRONZE") ?: ItemStack(Items.TROPICAL_FISH)
    GoalKind.COLLECTION -> collected(goal.item)
    GoalKind.ESSENCE, GoalKind.ITEM, GoalKind.NOTE -> named(goal.item)
        ?: Goals.id(goal)?.takeIf { goal.kind == GoalKind.ITEM }?.let(SkyItems::stack)
        ?: ItemStack(Items.PAPER)
}

private fun named(item: String) = SkyItems.catalog?.idOf(item)?.let(SkyItems::stack)

private fun collected(name: String) =
    Icons.counted(name) ?: named(name.removeSuffix(MenuCounts.COLLECTION)) ?: Icons.of("collection")

private fun dungeon() = Icons.counted("Catacombs") ?: ItemStack(Items.WITHER_SKELETON_SKULL)

/** Kuudra has a key for each tier; the first is only a Kuudra Key. */
private fun run(name: String) = when {
    name == Procs.NUCLEUS_RUNS -> ItemStack(Items.AMETHYST_CLUSTER)
    name in DungeonRuns.tiers -> named("$name Key") ?: named("Kuudra Key") ?: ItemStack(Items.MAGMA_CREAM)
    else -> dungeon()
}

internal fun share(goal: Goal, have: Long?) = ((have ?: 0).toDouble() / goal.amount).toFloat()

/** The chosen goal: how far it is, where you have it, what is missing for it and what you can do. */
internal class GoalDetails(
    private val amount: EditBox,
    private val choose: (Goal) -> Unit,
    private val onRemove: (Goal) -> Unit,
) {
    fun StyledComponents.all(goal: Goal?): Box {
        if (goal == null) return text("§7Type a goal above, or pick one to begin with")
        val parts = listOfNotNull(
            pictured(picture(picture(goal)), text("$goal")),
            pictured(row(if (goal.kind.isLevel) "§7Level" else "§7Amount"), field(amount, "e.g. 2x64")).takeIf {
                canCount(goal)
            },
            progress(goal).takeIf { goal.kind != GoalKind.NOTE },
            ways(goal).takeIf { goal.kind == GoalKind.ITEM },
            needed(goal),
            flow(buttons(goal)),
        )
        return groups(*parts.toTypedArray())
    }

    /** A note with the name of an item becomes a goal for it as soon as it has a number. */
    private fun canCount(goal: Goal) = goal.kind != GoalKind.NOTE || SkyItems.catalog?.idOf(goal.item) != null

    private fun StyledComponents.progress(goal: Goal): Box {
        val have = Goals.have(goal) ?: return text("§e${unknown(goal)}")
        val share = share(goal, have)
        val time = timeLeft(goal, have)?.let { "§7$it left" }.orEmpty()
        val count =
            ends(
                row("§f${grouped(have)} §7of ${grouped(goal.amount)}"),
                row(if (goal.isReached) "§aComplete" else time),
            )
        val places = if (goal.got == null) Goals.places(goal) else emptyList()
        val seen = SeenCounts.of(goal.item)?.let {
            ends(row("§7Seen", isSmall = true), row("§7${ago(it.at)}", isSmall = true))
        }
        val percent = "${(share * 100).toInt().coerceAtMost(100)}%"
        return rows(
            listOfNotNull(count, bar(share, percent), seen) + places.map { (name, count) ->
                ends(row("§7$name", isSmall = true), row("§7${grouped(count)}", isSmall = true))
            },
        )
    }

    private fun unknown(goal: Goal) = when (goal.kind.source) {
        GoalSource.POWDER -> "Go to the Dwarven Mines once to count"
        GoalSource.SEEN -> "Open ${goal.kind.menu.ifEmpty { Progress.menu(goal.item) }} once to count"
        GoalSource.COINS -> "Purse not seen yet"
        GoalSource.ITEMS, GoalSource.EVENTS, GoalSource.NONE -> ""
    }

    private fun ago(at: Long) = (Dates.now() - at).let { if (it < MINUTE) "just now" else "${Times.minutes(it)} ago" }

    private fun StyledComponents.ways(goal: Goal) = flow(
        listOf("Count all you have" to null, "Count from now on" to 0.0).map { (title, start) ->
            val isNow = (goal.got == null) == (start == null)
            button(title, isNow) { if (!isNow) change(goal, goal.copy(got = start, isReached = false)) }
        },
    )

    private fun change(old: Goal, new: Goal) = Goals.change { all -> all.map { if (it == old) new else it } }

    /** What the rest is crafted from. A click makes a part a goal of its own. */
    private fun StyledComponents.needed(goal: Goal): Box? {
        val catalog = SkyItems.catalog ?: return null
        val missing = goal.amount - (Goals.have(goal) ?: return null)
        val id = Goals.id(goal).takeIf { goal.kind == GoalKind.ITEM && missing > 0 } ?: return null
        val parts = MissingIngredients(catalog, Owned::count).plan(id, missing).parts.filter { it.missing > 0 }
        if (parts.isEmpty()) return null
        return list(
            "Still needed",
            parts.map { part ->
                val new = Goal(catalog.items[part.id]?.let(catalog::nameOf) ?: part.id, part.wanted)
                val press = Press(PageTip("Add goal: $new")) {
                    Goals.add(new)
                    choose(new)
                }
                line(SkyItems.stack(part.id), LineText("§c${grouped(part.missing)} §f${new.item}"), press = press)
            },
        )
    }

    private fun StyledComponents.buttons(goal: Goal) = buildList<Box> {
        val isItem = goal.kind == GoalKind.ITEM
        if (goal != Goals.now && !goal.isReached) add(button("Track") { Goals.first(goal) })
        if (isItem) nearest(goal)?.let { spot -> add(button("Show path") { show(spot) }) }
        val id = Goals.id(goal).takeIf { isItem }
        if (id != null && (Sacks.count(id) ?: 0) > 0) {
            add(button("Pull from sacks") { run("pull ${goal.item}") })
        }
        if (id != null && SkyItems.catalog?.let { MissingIngredients(it, Owned::count).recipe(id) } != null) {
            add(button("View recipe") { run("craft ${goal.amount} ${goal.item}") })
        }
        add(button("Remove") { onRemove(goal) })
    }

    /** Another part of Geode opens its screen; while that is off you hear of it. */
    private fun run(line: String) {
        Commands.run(line).takeIf { it.isNotEmpty() }?.let(Chats::tell)
    }

    private fun show(spot: NamedSpot) {
        Waypoints.mark(spot.name.plain, spot.at.below())
        Minecraft.getInstance().gui.setScreen(null)
    }

    /** The closest place on foot where this grows or lies, on the map of this island. */
    private fun nearest(goal: Goal): NamedSpot? {
        val catalog = SkyItems.catalog ?: return null
        val name = Goals.id(goal)?.let { raw(catalog, it) } ?: return null
        val spots = Routes.spots(ORES).filter { " $name".endsWith(" ${it.name.plain}") }.ifEmpty { return null }
        val far = Minecraft
            .getInstance()
            .player
            ?.position()
            ?.let(Routes::distances) ?: return null
        val all = Routes.spots()
        return spots.minBy { far[all.indexOf(it)] }
    }

    private fun raw(catalog: Catalog, id: String) = catalog.items[catalog.raw(id).id]?.let(catalog::nameOf)

    private companion object {
        const val MINUTE = 60_000L

        /** What the maps call a place where ores and gems are. */
        const val ORES = "grind_ores"
    }
}
