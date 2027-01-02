package dev.omega24.geode.module.chatlines

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.PlayerChat
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatLines
import dev.omega24.geode.hud.ChatMotion
import dev.omega24.geode.hud.LoudLook
import dev.omega24.geode.hud.PartStyle
import dev.omega24.geode.hud.Style
import net.minecraft.network.chat.ClickEvent

/** How each line of the chat comes, how wide and large it is, and what a click on it does. */
class Main : Module() {
    override fun Scope.start() {
        val motion = setting("motion", OFF, Style.MOTION.kind) { ChatMotion.speed = speed(it) }
        ChatMotion.speed = speed(motion.value)
        val fit = switch("fit") { ChatBox.fits = it }
        ChatBox.fits = fit.value
        val places = LoudLook.entries
        val loud = setting("loud", places[0].word, Kind.Choice(places.map { it.word })) { word ->
            ChatLines.loud = places.first { it.word == word }
        }
        ChatLines.loud = places.first { it.word == loud.value }
        val small = switch("small", false) { ChatLines.isSmall = it }
        ChatLines.isSmall = small.value
        val takes by switch("id", false)
        val isMarked by switch("markdown", false)
        val hasEmotes by switch("emotes", false)
        Chats.heard.listen { message ->
            if (!isMarked && !hasEmotes) return@listen
            if (PlayerChat.read(message.plain) == null) return@listen
            val name = message.shown.string.indexOf(WORDS)
            if (name < 0) return@listen
            message.shown = Words.change(message.shown, name + WORDS.length) { text ->
                val marked = if (isMarked) Words.markdown(text) else text
                if (hasEmotes) Words.emotes(marked) else marked
            }
        }
        Chats.heard.listen { message ->
            val id = (if (takes) PROFILE_ID.find(message.plain) else null)?.groupValues?.get(1) ?: return@listen
            message.shown = message.shown.copy().withStyle {
                it.withClickEvent(ClickEvent.SuggestCommand(id)).withInsertion(id)
            }
        }
        onStop {
            ChatMotion.speed = null
            ChatBox.fits = false
            ChatLines.loud = places[0]
            ChatLines.isSmall = false
        }
    }

    private fun speed(word: String) = if (word == OFF) null else PartStyle.SPEEDS[word]

    private companion object {
        const val OFF = "off"

        /** Behind the name of a player. */
        const val WORDS = ": "
        val PROFILE_ID by HypixelValues.pattern("profile.id")
    }
}
