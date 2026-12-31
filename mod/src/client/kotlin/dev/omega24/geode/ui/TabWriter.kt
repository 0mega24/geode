package dev.omega24.geode.ui

import dev.omega24.geode.game.Chats
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatTab
import dev.omega24.geode.hud.OpenTabs
import dev.omega24.geode.loader.SwappableListener
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents

/** What you write while a tab is open goes to its channel, when you want that; one of your own says itself where to. */
object TabWriter {
    var isOn = false
    private var person: String? = null
    private val tab get() = OpenTabs.only?.takeIf { (isOn || it.isOwn) && ChatBox.isOurs }

    /** Who gets it; null when your words go where they go without a tab. */
    val target get() = tab?.let { if (it == ChatTab.PRIVATE) person else it.title.takeIf { _ -> it.writes != null } }

    /** What stands before your words then. */
    private val command: String? get() {
        val writes = tab?.writes ?: return null
        return if (tab == ChatTab.PRIVATE) person?.let { "/$writes $it " } else "/$writes "
    }

    /** Whoever writes to you while you answer somebody else does not get your words. */
    fun typing(words: String) {
        if (words.isEmpty() || person == null) person = OpenTabs.heard.partner
    }

    internal fun start() = SwappableListener.of(ClientSendMessageEvents.ALLOW_CHAT).register { words ->
        val command = command?.takeIf { ChatBox.isOpen } ?: return@register true
        if (!Chats.send(command + words)) Chats.tell("§cToo fast, not sent: §f$words")
        false
    }
}
