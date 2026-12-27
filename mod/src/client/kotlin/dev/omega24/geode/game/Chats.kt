package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.log
import dev.omega24.geode.hud.Theme
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/** One chat line that arrives. Whoever listens may hide it or show something else in its place. */
class Message(val text: Component) {
    val plain = text.plain

    /** With `§` codes. */
    val coded by lazy { text.coded }
    var isHidden = false
    var shown = text
}

/** Chat in both directions. */
object Chats {
    val heard = Signal<Message>()
    private var last: Message? = null
    private var lastSent = 0L

    internal fun start() {
        ClientReceiveMessageEvents.ALLOW_GAME.register { text, isOverlay ->
            if (isOverlay || !Boards.place.inSkyBlock) {
                last = null
                true
            } else {
                Message(text)
                    .also {
                        last = it
                        heard.send(it)
                    }.let { !it.isHidden }
            }
        }
        ClientSendMessageEvents.MODIFY_COMMAND.register { line -> rewrite(line) }
        ClientReceiveMessageEvents.MODIFY_GAME.register { text, isOverlay ->
            last?.takeIf { !isOverlay && it.text === text }?.shown ?: text
        }
    }

    private var rewrite: (String) -> String = { it }

    /** Changes a command, without its `/`, before it goes to the server. */
    fun command(scope: Scope, change: (String) -> String) {
        rewrite = change
        scope.onStop { rewrite = { it } }
    }

    /** A line that only you see. */
    fun tell(coded: String) = tell(Theme.paint(coded))

    fun tell(text: Component) {
        Minecraft.getInstance().player?.sendSystemMessage(text)
    }

    /**
     * Sends [line], as a command when it starts with `/`. It needs a [Press]: one key or click is one line.
     * Faster than a person could do it, nothing is sent. Nothing else in Geode may send.
     */
    fun send(line: String): Boolean {
        val connection = Minecraft.getInstance().player?.connection ?: return false
        if (!Press.take()) {
            check(!FabricLoader.getInstance().isDevelopmentEnvironment) { "nobody pressed a key for: $line" }
            log.error("Nobody pressed a key for it, not sent: {}", line)
            return false
        }
        val now = System.currentTimeMillis()
        if (now - lastSent < FASTEST) {
            log.warn("Too fast, not sent: {}", line)
            return false
        }
        lastSent = now
        if (line.startsWith("/")) connection.sendCommand(line.substring(1)) else connection.sendChat(line)
        return true
    }

    private const val FASTEST = 250L
}
