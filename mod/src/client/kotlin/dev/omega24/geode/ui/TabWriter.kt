package dev.omega24.geode.ui

import dev.omega24.geode.game.Chats
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.ChatTab
import dev.omega24.geode.hud.OpenTabs
import dev.omega24.geode.loader.SwappableListener
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents

/** What you write while a tab is open goes to its channel. */
object TabWriter {
    var isOn = false
    private var person: String? = null
    private val tab
        get() = OpenTabs.only?.takeIf {
            isOn && ChatBox.isOurs && it.writes != null && (it != ChatTab.PRIVATE || person != null)
        }

    /** Who gets it; null when your words go where they go without a tab. */
    val target get() = tab?.let { if (it == ChatTab.PRIVATE) person else it.title }

    /** Whoever writes to you while you answer somebody else does not get your words. */
    fun typing(words: String) {
        if (words.isEmpty() || person == null) person = OpenTabs.heard.partner
    }

    internal fun start() = SwappableListener.of(ClientSendMessageEvents.ALLOW_CHAT).register { words ->
        val tab = tab?.takeIf { ChatBox.isOpen } ?: return@register true
        val command = if (tab == ChatTab.PRIVATE) "${tab.writes} $person" else tab.writes
        if (!Chats.send("/$command $words")) Chats.tell("§cToo fast, not sent: §f$words")
        false
    }
}
