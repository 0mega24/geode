package dev.omega24.geode.ui

import dev.omega24.geode.game.Chats
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import java.util.Optional

/** What a right click on a line can do with the person who wrote it. Each choice is one press and one command. */
internal object PersonMenu {
    fun choices(name: String, line: Component): List<Pair<String, () -> Unit>> {
        if (name == Minecraft.getInstance().user.name) return emptyList()
        val profile = profile(name, line)?.let { listOf("Profile" to it) }.orEmpty()
        val commands = profile + listOf(
            "Invite to party" to "/party invite $name",
            "Visit" to "/visit $name",
            "Auctions" to "/ah $name",
            "Add friend" to "/friend add $name",
            "Ignore" to "/ignore add $name",
        )
        return listOf("Message" to { Chats.write("/msg $name ") }) +
            commands.map { (title, command) -> title to { Chats.send(command) } }
    }

    /** Hypixel opens it by the id and not by the name, and has it in the click of most lines. */
    private fun profile(name: String, line: Component): String? = line
        .visit(
            { style, _ ->
                val command = (style.clickEvent as? ClickEvent.RunCommand)?.command
                Optional.ofNullable(command?.takeIf { it.startsWith("/viewprofile ") })
            },
            Style.EMPTY,
        ).orElse(null) ?: Minecraft
        .getInstance()
        .connection
        ?.getPlayerInfo(name)
        ?.let { "/viewprofile ${it.profile.id}" }
}
