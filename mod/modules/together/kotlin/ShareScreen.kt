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
import dev.omega24.geode.together.PartyFacts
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

    /** The goal and the account that you pressed once to put out. */
    private var out: Pair<String, String>? = null
    private val rest = main.rest()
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
        val party = main.party.map { member(facts, it) }.ifEmpty { listOf(text("§7Party: §fnobody")) }
        return rows(
            listOf(text(state)) + party + listOfNotNull(
                text("§7Secrets in this run: §f${facts.count("secret")}").takeIf { sharing.choices.hasSecrets },
                text("§7Shared goals wait for the items, which Recipes loads").takeIf { main.lacksItems },
            ),
        )
    }

    /** What a muted member finds and points at is left out, until the game starts anew. */
    private fun StyledComponents.member(facts: PartyFacts, account: String): Box {
        val isHeard = facts.believes(account)
        val name = row("§7Party: ${if (isHeard) "§f" else "§8"}${main.nameOf(account)}")
        return headed(name, button(if (isHeard) "Mute" else "Unmute") { facts.believe(account, !isHeard) })
    }

    /** An invitation counts only while who sent it is in your party. A goal that you joined on another PC is none. */
    private fun StyledComponents.goals(goals: SharedGoals): Box {
        val all =
            goals.all.filter { it.state != GoalMembership.INVITED || it.maker in main.party || goals.isElsewhere(it) }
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
        val no = if (goals.isElsewhere(goal)) "Leave" else "No"
        val buttons = when {
            goals.isAsking(goal.id) -> listOf(row("§7waits for the server"))
            isMine -> listOf(button("End for all") { goals.end(goal.id) })
            isIn -> listOf(button("Leave") { goals.leave(goal.id) })
            goal.state == GoalMembership.LEFT -> listOf(button("Join again") { goals.join(goal.id) })
            else -> listOf(button(no) { goals.leave(goal.id) }, button("Join") { goals.join(goal.id) })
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
        val head = row(wordsOf(goals, goal, who) + who.joinToString(transform = main::nameOf))
        val members = if (isMine) {
            (goal.members.keys - goals.me + goal.asked).map { putOut(goals, goal, it) }
        } else {
            emptyList()
        }
        return rows(listOf(headed(head, beside(*buttons.toTypedArray()))) + items + members)
    }

    private fun wordsOf(goals: SharedGoals, goal: SharedGoal, who: Set<String>) = when {
        goals.isElsewhere(goal) -> "§eJoined on another PC, with "
        goal.state == GoalMembership.INVITED -> "§eInvitation from "
        goal.state == GoalMembership.LEFT -> "§8You left "
        who.isEmpty() -> "§7With nobody yet"
        else -> "§7With "
    }

    private fun StyledComponents.putOut(goals: SharedGoals, goal: SharedGoal, account: String): Box {
        val isSure = out == goal.id to account
        val words = if (isSure) "§cReally put out" else "Put out"
        return headed(
            row("§7${main.nameOf(account)}${if (account in goal.asked) "§8, asked" else ""}"),
            button(words, isChosen = isSure) {
                if (isSure) goals.putOut(goal.id, account)
                out = (goal.id to account).takeIf { !isSure }
            },
        )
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
            "The goals that you made end, and sharing is off, soon also on your other PCs. A copy from before an update keeps it for up to 30 days"
        return list(
            "What the server has of you",
            listOf(text(about, isSmall = true)) + rest.map { text("§7Stays on this PC: §f$it", isSmall = true) } +
                flow(buttons) + main.answer.map { text(it) },
        )
    }

    private companion object {
        /** In pixels of the game. */
        const val WIDTH = 320
    }
}
