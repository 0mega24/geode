package dev.omega24.geode.module.tabs

import dev.omega24.geode.core.Dates
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.PlayerChat

/**
 * Where your words go without a command. Hypixel only says it when it changes, so it is not known before. The idea and
 * the patterns are from CurrentChatDisplay of SkyHanni (LGPL-2.1).
 */
class Channel(private val now: () -> Long = Dates::now) {
    private var last: String? = null

    /** A conversation with one player ends when nobody says anything for five minutes. */
    private var end = Long.MAX_VALUE
    val name get() = last?.takeIf { now() < end }

    fun read(plain: String) {
        val with = PRIVATE.find(plain)?.groupValues?.get(1)
        val changed = CHANGED.find(plain)?.groupValues?.get(1)
        when {
            with != null -> {
                last = with
                end = now() + TALK_MS
            }

            changed != null || LEFT in plain -> {
                last = (changed ?: "all").lowercase().replaceFirstChar(Char::uppercase)
                end = Long.MAX_VALUE
            }

            end != Long.MAX_VALUE && PlayerChat.read(plain)?.name == last -> {
                end = now() + TALK_MS
            }
        }
    }

    private companion object {
        val CHANGED by HypixelValues.pattern("chat.channel_changed")
        val LEFT by HypixelValues.pattern("chat.channel_left")
        val PRIVATE by HypixelValues.pattern("chat.channel_private")
        const val TALK_MS = 5 * 60_000L
    }
}
