package dev.omega24.geode.test

import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Texts
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket
import net.minecraft.util.FormattedCharSequence
import java.util.concurrent.ConcurrentHashMap

/** What the game made letters of since the last [forget]. */
object PreparedTexts {
    private val all: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @JvmStatic
    fun keep(text: FormattedCharSequence) {
        all += Fits.words(text)
    }

    fun forget() = all.clear()

    fun has(words: String) = all.any { words in it }

    override fun toString() = all.filter { it.isNotBlank() }.sorted().toString()
}

/** A level is a number in each place where the server writes one, and not where a player does. */
class RomanNumbersTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            context.window(2576, 1415, 4)
            // The numbers do not need the menus of Geode.
            context.command("menu off")
            fake.sidebar(" §7⏣ §bVillage", "Slayer Quest", "§4Revenant Horror IV", PURSE)
            fake.tab("Area: §bHub", "Profile: §aApple", " ", "§3§lMinions:", " §r§71x §bClay XI §a[ACTIVE]")
            world.server.runCommand(
                "execute at @p run summon armor_stand ~ ~1 ~4 {Marker:1b,Invisible:1b,NoGravity:1b," +
                    "CustomNameVisible:1b,CustomName:\"Sven Packmaster III\"}",
            )
            world.server.runCommand(
                "execute at @p run setblock ~ ~1 ~3 oak_sign[rotation=8]" +
                    "{front_text:{messages:[\"Mining XL\",\"\",\"\",\"\"]}}",
            )
            for (isOurs in listOf(true, false)) {
                for (part in listOf("scoreboard", "tablist", "boss")) {
                    context.command("$part ${if (isOurs) "on" else "off"}")
                }
                shown(context, fake, if (isOurs) "geode" else "vanilla", ALL.values, ALL.keys)
            }
            context.command("theme roman off")
            shown(context, fake, "roman", ALL.keys, ALL.values)
            context.command("theme roman reset")
            listOf("scoreboard", "tablist", "boss", "menu").forEach { context.command("$it reset") }
        }
    }

    private fun shown(
        context: ClientGameTestContext,
        fake: FakeSkyBlock,
        name: String,
        wanted: Collection<String>,
        gone: Collection<String>,
    ) {
        fake.boss(Component.literal("§fObjective: §eReach Coal Collection II"))
        fake.chat("  Bayou Hook XII")
        fake.chat("§b[MVP+] Someone§f: my $SAID")
        fake.actionBar("§bCombat XXV")
        fake.send(ClientboundSetTitleTextPacket(Component.literal("§cFloor VII")))
        PreparedTexts.forget()
        Texts.forget()
        context.settle()
        context.shot("roman-$name")
        // The list of players lies over the side bar.
        context.input.holdKey { it.keyPlayerList }
        context.settle()
        context.shot("roman-$name-tab")
        context.input.releaseKey { it.keyPlayerList }
        context.setScreen { ChatScreen(TYPED, false) }
        context.settle()
        context.shot("roman-$name-typed")
        context.setScreen { null }
        val lost = (wanted + SAID + TYPED).filterNot(PreparedTexts::has)
        check(lost.isEmpty()) { "$name: nothing shows $lost but $PreparedTexts" }
        val wrong = gone.filter(PreparedTexts::has)
        check(wrong.isEmpty()) { "$name: $wrong shows" }
        check(context.on { ChatBox.all.any { "Bayou Hook XII" in it.plain } }) { "$name: a search no longer finds it" }
    }

    private companion object {
        /** What the server writes in each place, and what you see. */
        val ALL = mapOf(
            "Horror IV" to "Horror 4",
            "Clay XI" to "Clay 11",
            "Collection II" to "Collection 2",
            "Hook XII" to "Hook 12",
            "Combat XXV" to "Combat 25",
            "Floor VII" to "Floor 7",
            "Packmaster III" to "Packmaster 3",
            "Mining XL" to "Mining 40",
        )
        const val SAID = "Growth VI"
        const val TYPED = "Smite IX"
    }
}
