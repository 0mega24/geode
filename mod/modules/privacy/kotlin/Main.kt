package dev.omega24.geode.module.privacy

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.PlayerChat
import dev.omega24.geode.game.Privacy
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.TextReplacements
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.ChatBox
import net.minecraft.client.Minecraft

/** For streams and pictures. The idea of doing it where text is drawn is from Odin (BSD-3) and NoFrills (GPL-3.0). */
class Main : Module() {
    override val page = SettingsPage.SYSTEM
    override val title = "Streamer mode"
    override val onByDefault get() = false

    /** As they are written: a player called Gold must not change each `gold` in the game. */
    private val names = HashMap<String, String>()
    private var players = 0

    override fun Scope.start() {
        val own by setting("name", "Your name as", "Me", Kind.Text) { TextReplacements.forget() }
        val others by switch("others", "Names of others too") { TextReplacements.forget() }
        val lobby by switch("lobby", "Number of the lobby") { TextReplacements.forget() }
        val me = Minecraft.getInstance().user.name

        fun learn(name: String) {
            if (name == me || !Privacy.isName(name) || name in names) return
            names[name] = "Player${++players}"
            TextReplacements.forget()
        }
        TextReplacements.replace(this) { word ->
            when {
                word.equals(me, ignoreCase = true) -> own
                others && names.isNotEmpty() && word in names -> names[word]
                lobby && word[0] in "mML" && Privacy.isLobby(word) -> "lobby"
                else -> null
            }
        }
        ScreenTextReader.tab.groups.forEach { group -> group.players.forEach { learn(it.name) } }
        ScreenTextReader.tabRead.listen { tab ->
            tab.groups.forEach { group -> group.players.forEach { learn(it.name) } }
        }

        fun hear(line: String) {
            Privacy.ranked(line).forEach(::learn)
            PlayerChat.read(line)?.let { learn(it.name) }
        }
        // What was said before stands in the chat as well.
        ChatBox.all.forEach { hear(it.plain) }
        Chats.heard.listen { hear(it.plain) }
        var ticks = 0
        GameEvents.tick.listen { game ->
            if (++ticks % 20 != 0) return@listen
            // Hypixel's own figures are players of the second version; people are of the fourth.
            for (player in game.level?.players().orEmpty()) {
                if (player.uuid.version() == 4) learn(player.gameProfile.name)
            }
        }
        onStop {
            names.clear()
            players = 0
        }
    }
}
