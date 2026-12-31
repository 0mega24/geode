package dev.omega24.geode.ui

import dev.omega24.geode.game.Chats
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatTab
import dev.omega24.geode.hud.OpenTabs
import dev.omega24.geode.loader.SwappableListener
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents

/**
 * What you write while a tab is open goes to its channel, or nowhere: never to others who would read it then. A tab of
 * your own says itself where to.
 */
object TabWriter {
    var isOn = false
    private var person: String? = null
    private val tab get() = OpenTabs.only?.takeIf { (isOn || it.isOwn) && ChatBox.isOurs && it.writes != null }

    /** What stands before your words; null when nobody is there who could get them. */
    private val command get() = tab?.writes?.let { writes ->
        if (tab == ChatTab.PRIVATE) person?.let { "/$writes $it " } else "/$writes "
    }

    /** Whether the open tab has a channel, but your words cannot go there. */
    val isStuck get() = tab != null && command == null

    /** Who gets it; null when your words go where they go without a tab. */
    val target get() = tab?.let {
        when {
            isStuck -> NOBODY
            it == ChatTab.PRIVATE -> "to ${person.orEmpty()}"
            it.isOwn -> "to /${it.writes.orEmpty()}"
            else -> "to ${it.title}"
        }
    }

    /** Whoever writes to you while you answer somebody else does not get your words. */
    fun typing(words: String) {
        if (words.isEmpty() || person == null) person = OpenTabs.heard.partner
    }

    internal fun start() = SwappableListener.of(ClientSendMessageEvents.ALLOW_CHAT).register { words ->
        if (!ChatBox.isOpen || tab == null) return@register true
        val command = command
        if (command == null) {
            Chats.tell("§cNot sent, $NOBODY: §f$words")
        } else if (!Chats.send(command + words)) {
            Chats.tell("§cToo fast, not sent: §f$words")
        }
        false
    }

    private const val NOBODY = "nobody has written to you yet"
}
