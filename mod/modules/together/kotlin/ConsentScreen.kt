package dev.omega24.geode.module.together

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.together.Fact
import dev.omega24.geode.together.Messages
import dev.omega24.geode.together.PartyRun
import dev.omega24.geode.together.Ping
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.plate
import net.minecraft.client.gui.screens.Screen
import java.net.URI

/** What goes to the server, before any of it does. Both answers look the same, and to close it is a no. */
class ConsentScreen(private val main: Main, server: URI, private val parent: Screen?) :
    CanvasScreen("Share with your party"),
    CoversHud {
    private val page = MenuPage(
        widths = WIDTH..WIDTH,
        still = StillParts(
            top = { headline("Share with your party over §b${server.authority}§f?") },
            foot = { grid(listOf(answer("Yes, share", ::agree), answer("No, turn it off", ::onClose)), 2) },
        ),
    ) { groups(*(ABOUT.map { (title, lines) -> part(title, lines) } + part("An example", EXAMPLE)).toTypedArray()) }

    private fun StyledComponents.part(title: String, lines: List<String>) =
        list(title, lines.map { text("§7$it", isSmall = true) })

    private fun StyledComponents.answer(words: String, click: () -> Unit) =
        plate(centred(row(words)), press = Press(click = click))

    private fun agree() {
        main.agree()
        minecraft.gui.setScreen(parent)
    }

    override fun onClose() {
        main.stop()
        minecraft.gui.setScreen(parent)
    }

    override fun Canvas.draw() = page.draw(this, this@ConsentScreen)

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    private companion object {
        /** In pixels of the game. */
        const val WIDTH = 340
        const val FRIEND = "00000000-0000-4000-8000-000000000002"

        val ABOUT = listOf(
            "What goes to this server" to listOf(
                "Who you are: your name and account. Mojang confirms them; your password and your Minecraft token never go there",
                "While you play SkyBlock: the name of the Hypixel server and the accounts in your party",
                "The dungeon secrets that you find, and the blocks that you ping",
                "For shared goals: what you gained, locked with keys that only the members have",
                "As with every website, your IP address",
            ),
            "What it is for" to listOf(
                "The party sees your secrets and pings in the same run, and the members of a goal add up what they gained",
            ),
            "Who can read it" to listOf(
                "The party, and the members of each goal that you join",
                "Who runs the server can read all but the content of goals. They see who is in a goal, and when it changes",
            ),
            "How long it stays" to listOf(
                "Secrets and pings are never saved",
                "The sign-in lasts 30 days. Goals and the keys of your last 4 PCs stay until you delete them",
                "Before an update the server saves a copy of all it has. What you delete stays in it for up to 30 days",
                "§f/geode party-share§7 shows what is there, saves a copy, deletes all of it and stops. Off in the settings stops it too",
            ),
        )

        /** Made by the code that sends the real ones. */
        val EXAMPLE = listOf(
            Messages.event("here", "party", Messages.here(PartyRun("mini12AB", setOf(FRIEND)))),
            Messages.event("party", "fact", Messages.seen(listOf(Fact("dungeon", "secret", "Altar/3", 1)))),
            Messages.event("party", "ping", Messages.place(Ping(FRIEND, -120, 69, 34, 0))),
        ).map { "$it" }
    }
}
