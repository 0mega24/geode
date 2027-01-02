package dev.omega24.geode.module.together

import dev.omega24.geode.core.grouped
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.GoalKind
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.together.GoalCounting
import dev.omega24.geode.together.GoalMembership
import dev.omega24.geode.together.ServerConnection.ConnectionState
import dev.omega24.geode.together.SharedGoal
import dev.omega24.geode.together.SharedGoals
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.exact
import dev.omega24.geode.ui.components.line
import net.minecraft.client.gui.screens.Screen

/** What you share now, the goals with others, and all that the server has of you. */
class ShareScreen(private val main: Main, private val parent: Screen?) :
    CanvasScreen("Sharing"),
    CoversHud {
    /** You pressed once to delete all; the second time does it. */
    private var isSure = false
    private val page = MenuPage(
        widths = WIDTH..WIDTH,
        still = StillParts(top = { headline("Sharing", main.server?.let { "§b${it.authority}" }.orEmpty()) }),
        fit = PageFit(isFull = true),
    ) { groups(*listOfNotNull(state(), main.sharing?.goals?.let { goals(it) }, data()).toTypedArray()) }

    /** The line and the others change it at any time. */
    override fun tick() = page.renew()

    override fun onClose() = minecraft.gui.setScreen(parent)

    override fun Canvas.draw() = page.draw(this, this@ShareScreen)

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    private fun StyledComponents.state(): Box {
        if (main.server == null) return text("§7Sharing is off or has no server. Both are in the settings")
        val sharing = main.sharing ?: return text("§7You share nothing now")
        val facts = sharing.line.facts
        val state = when {
            sharing.line.state == ConnectionState.TOGETHER -> "§aConnected"
            sharing.line.state == ConnectionState.REFUSED -> "§cThis server does not let your account in"
            facts.run == null -> "§7Starts when Hypixel says that you are on SkyBlock"
            else -> "§eThe server does not answer. What you find is sent later"
        }
        val party = main.party
            .map(main::nameOf)
            .ifEmpty { listOf("nobody") }
        return rows(
            listOfNotNull(
                text(state),
                text("§7Party: §f${party.joinToString()}"),
                text("§7Secrets in this run: §f${facts.count("secret")}").takeIf { sharing.choices.hasSecrets },
                text("§7Shared goals wait for the items, which Recipes loads").takeIf { main.lacksItems },
            ),
        )
    }

    /** An invitation counts only while who sent it is in your party. */
    private fun StyledComponents.goals(goals: SharedGoals): Box {
        val all = goals.all.filter { it.state != GoalMembership.INVITED || it.maker in main.party }
        return list("Shared goals", all.map { goal(goals, it) } + listOfNotNull(offer(goals)))
    }

    /** Your goal of now, for all who are in your party. */
    private fun StyledComponents.offer(goals: SharedGoals): Box? {
        val goal = Goals.now?.takeIf { it.kind == GoalKind.ITEM && it.amount > 0 }
            ?: return text("§7Only a goal for an item can be shared")
        val item = Goals.id(goal) ?: return null
        if (goals.all.any { item in it.items && it.state == GoalMembership.JOINED }) return null
        val party = main.party
        if (party.isEmpty()) return text("§7In a party you can share §f$goal")
        return button("Share $goal with your party") {
            goals.make(GoalCounting.GAINED, mapOf(item to goal.amount), party)
        }
    }

    private fun StyledComponents.goal(goals: SharedGoals, goal: SharedGoal): Box {
        val isIn = goal.state == GoalMembership.JOINED
        val isMine = goal.maker == goals.me
        val who = if (isIn) goal.members.keys - goals.me else setOf(goal.maker)
        val buttons = when {
            goals.isAsking(goal.id) -> listOf(row("§7waits for the server"))
            isMine -> listOf(button("End for all") { goals.end(goal.id) })
            isIn -> listOf(button("Leave") { goals.leave(goal.id) })
            goal.state == GoalMembership.LEFT -> listOf(button("Join again") { goals.join(goal.id) })
            else -> listOf(button("No") { goals.leave(goal.id) }, button("Join") { goals.join(goal.id) })
        }
        val words = when (goal.state) {
            GoalMembership.INVITED -> "§eInvitation from "
            GoalMembership.JOINED -> "§7With "
            GoalMembership.LEFT -> "§8You left "
        }
        val items = goal.items.map { (item, amount) ->
            val now = goals.progress(goal.id, item)
            val have = now?.let { "§7you ${short(it.mine.toDouble())} · §f${short(it.have.toDouble())}§7/" }.orEmpty()
            val share = now?.let { (it.have.toFloat() / amount).coerceAtMost(1f) }
            val name = SkyItems.name(item)
            val exact = if (now == null) {
                exact(amount, name)
            } else {
                "${grouped(now.mine)} from you, ${exact(now.have, amount, name)}"
            }
            val value = "$have${short(amount.toDouble())}"
            line(SkyItems.stack(item), LineText(name, value, share = share, exact = exact))
        }
        val head = row(words + who.joinToString(transform = main::nameOf))
        return rows(listOf(headed(head, beside(*buttons.toTypedArray()))) + items)
    }

    private fun StyledComponents.data(): Box? {
        if (main.server == null) return null
        val delete = button(if (isSure) "§cReally delete all" else "Delete all", isChosen = isSure) {
            if (isSure) main.delete()
            isSure = !isSure
        }
        val buttons = listOf(
            button("Show") { main.read() },
            button("Save a copy") { main.copy() },
            delete,
            button("Stop sharing") {
                main.stop()
                onClose()
            },
        )
        val about = "§7Delete all takes it from the server and from this PC. " +
            "The goals that you made end, and sharing is off. A copy from before an update keeps it for up to 30 days"
        return list(
            "What the server has of you",
            listOf(text(about, isSmall = true), flow(buttons)) + main.answer.map { text(it) },
        )
    }

    private companion object {
        /** In pixels of the game. */
        const val WIDTH = 320
    }
}
