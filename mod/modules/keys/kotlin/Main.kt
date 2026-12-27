package dev.omega24.geode.module.keys

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming

/** One key or one short word is one command, never more: Hypixel does not allow macros. */
class Main : Module() {
    override val page = Page.KEYS
    override val title = "Hotkeys and short commands"
    override val help = "Write them with commas between, such as: h warp hub, j pets"

    override fun Scope.start() {
        var keys = emptyMap<String, String>()
        var words = emptyMap<String, String>()
        val hotkeys by setting("hotkeys", "Key, then command", "", Kind.Text) { keys = Pairs.read(it, Pairs::key) }
        val short by setting("short", "Short word, then command", "", Kind.Text) { words = Pairs.read(it) }
        keys = Pairs.read(hotkeys, Pairs::key)
        words = Pairs.read(short)
        Incoming.key.listen { key ->
            if (Boards.place.inSkyBlock) keys[key]?.let { Chats.send("/$it") }
        }
        Chats.command(this) { line ->
            val word = line.substringBefore(' ')
            words[word]?.let { it + line.removePrefix(word) } ?: line
        }
    }
}

object Pairs {
    /** `h warp hub, j pets` */
    fun read(text: String, name: (String) -> String = { it.removePrefix("/") }) = text
        .split(',')
        .map { it.trim() }
        .filter { ' ' in it }
        .associate { name(it.substringBefore(' ')) to it.substringAfter(' ').trim().removePrefix("/") }

    /** As the game calls it; `h` is `key.keyboard.h`. */
    fun key(name: String) = if ('.' in name) name else "key.keyboard.${name.lowercase()}"
}
