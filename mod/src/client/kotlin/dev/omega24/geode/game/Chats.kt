package dev.omega24.geode.game

import com.mojang.brigadier.builder.LiteralArgumentBuilder
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.log
import dev.omega24.geode.hud.Theme
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.ClientSuggestionProvider
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundCommandsPacket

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

    private var words: () -> Map<String, String> = { emptyMap() }
    private val completed = HashSet<String>()

    /** Short words for commands, both without `/`. They are written out before they go to the server. */
    fun words(scope: Scope, get: () -> Map<String, String>) {
        words = get
        scope.onStop { words = { emptyMap() } }
        complete()
        Incoming.packet.listen(scope) { if (it is ClientboundCommandsPacket) complete(isNew = true) }
    }

    private fun rewrite(line: String): String {
        val word = line.substringBefore(' ')
        return words()[word]?.let { it + line.removePrefix(word) } ?: line
    }

    private fun root() = Minecraft
        .getInstance()
        .connection
        ?.commands
        ?.root

    /** Tab knows the short words too. The server sends its list of commands again on every island. */
    fun complete(isNew: Boolean = false) {
        if (isNew) completed.clear()
        val root = root() ?: return
        for (word in words().keys) {
            if (root.getChild(word) != null) continue
            root.addChild(LiteralArgumentBuilder.literal<ClientSuggestionProvider>(word).executes { 0 }.build())
            completed += word
        }
    }

    /** Whether the server has a command with this name, which a short word would hide. */
    fun isTaken(word: String) = word !in completed && root()?.getChild(word) != null

    /** Opens the chat with [line] in it; you send it or not. */
    fun write(line: String) = Minecraft.getInstance().gui.setScreen(ChatScreen(line, false))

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
