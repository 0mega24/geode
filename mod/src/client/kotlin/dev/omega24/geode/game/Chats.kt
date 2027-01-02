package dev.omega24.geode.game

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.RequiredArgumentBuilder
import com.mojang.brigadier.tree.CommandNode
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.log
import dev.omega24.geode.hud.OpenTabs
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.loader.MixinCalls
import dev.omega24.geode.loader.SwappableListener
import dev.omega24.geode.mixin.CommandsAccessor
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.client.multiplayer.ClientSuggestionProvider
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket
import net.minecraft.network.protocol.game.ClientboundCommandsPacket
import java.util.Optional

/** One chat line that arrives. Whoever listens may hide it or show something else in its place. */
class Message(val text: Component) {
    val plain = text.plain

    /** With `§` codes. */
    val coded by lazy { text.coded }

    /** What shows when you point at it, with `§` codes. */
    val hover: String? by lazy {
        text
            .visit(
                { style, _ -> Optional.ofNullable((style.hoverEvent as? HoverEvent.ShowText)?.value()) },
                Style.EMPTY,
            ).map { it.coded }
            .orElse(null)
    }
    var isHidden = false
    var shown = text
}

/** What you send, without the slash. */
class Command(val line: String) {
    var isStopped = false
}

/** One thing that Tab offers, with a note beside it. */
class Hint(val text: String, val note: String? = null)

/** Chat in both directions. */
object Chats {
    val heard = Signal<Message>()

    /** A command on its way to the server. */
    val commanding = Signal<Command>()

    /** The last thing that happens to a line of the server, with the name of the person who wrote it. */
    var finish: (Component, String?) -> Component = { line, _ -> line }

    private var last: Message? = null
    private var lastSent = 0L

    internal fun start() {
        SwappableListener.of(ClientReceiveMessageEvents.ALLOW_GAME).register { text, isOverlay ->
            if (isOverlay || !Boards.isChatOfSkyBlock) {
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
        SwappableListener.of(ClientSendMessageEvents.ALLOW_COMMAND).register { line ->
            Command(line).also(commanding::send).isStopped.not()
        }
        SwappableListener.of(ClientSendMessageEvents.MODIFY_COMMAND).register { line -> rewrite(line) }
        SwappableListener.of(ClientReceiveMessageEvents.MODIFY_GAME).register { text, isOverlay ->
            val message = last?.takeIf { !isOverlay && it.text === text } ?: return@register text
            val name = PlayerChat.read(message.plain)?.name
            message.shown = finish(message.shown, name)
            OpenTabs.wrote(message.shown, ChatSource.of(message.plain), name)
            message.shown
        }
    }

    /** What Geode says to [line], as you type it behind `/geode`. While its feature is off, one click turns that on. */
    fun answer(line: String): MixinCalls.Answer {
        val off = Modules.stopped(line.substringBefore(' '))
            ?: return Commands.run(line).let { MixinCalls.Answer(Theme.paint(it), it.startsWith("§c")) }
        val click = ClickEvent.RunCommand("/geode ${off.key} on")
        val button = Theme.paint("§8[§aTurn on§8]").copy().withStyle { it.withClickEvent(click) }
        return MixinCalls.Answer(Theme.paint("§f${off.title} §7is off. ").copy().append(button), false)
    }

    private var words: () -> Map<String, String> = { emptyMap() }
    private val completed = HashSet<String>()

    /** Short words for commands, both without `/`. They are written out before they go to the server. */
    fun words(scope: Scope, get: () -> Map<String, String>) {
        words = get
        scope.onStop { words = { emptyMap() } }
        complete()
        GameEvents.packet.listen(scope) { if (it is ClientboundCommandsPacket) complete(isNew = true) }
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

    private val hints = HashMap<String, (String) -> List<Hint>>()
    private val servers = HashMap<String, CommandNode<*>?>()

    /** Tab offers what [find] gives for the text behind the command [word]. The server still gets it as you write it. */
    fun hint(scope: Scope, word: String, find: (String) -> List<Hint>) {
        hints[word] = find
        hint(word)
        scope.onStop {
            hints -= word
            if (word in servers) put(word, servers.remove(word))
        }
        GameEvents.packet.listen(scope) {
            if (it is ClientboundCommandsPacket) {
                servers -= word
                hint(word)
            }
        }
    }

    private fun hint(word: String) {
        val old = root()?.getChild(word)
        val what = RequiredArgumentBuilder
            .argument<ClientSuggestionProvider, String>("what", StringArgumentType.greedyString())
            .suggests { _, builder ->
                for (hint in hints[word]?.invoke(builder.remaining).orEmpty()) {
                    builder.suggest(hint.text, hint.note?.let(Component::literal))
                }
                builder.buildFuture()
            }.executes { 0 }
        put(
            word,
            LiteralArgumentBuilder
                .literal<ClientSuggestionProvider>(word)
                .executes { 0 }
                .then(what)
                .build(),
        )
        servers[word] = old
    }

    @Suppress("UNCHECKED_CAST")
    private fun put(word: String, node: CommandNode<*>?) {
        val root = root() ?: return
        root as CommandsAccessor
        root.`geode$children`().remove(word)
        root.`geode$literals`().remove(word)
        if (node != null) root.addChild(node as CommandNode<ClientSuggestionProvider>)
    }

    /** Whether the server has a command with this name, which a short word would hide. */
    fun isTaken(word: String) = word !in completed && root()?.getChild(word) != null

    /** Opens the chat with [line] in it; you send it or not. */
    fun write(line: String) = Minecraft.getInstance().gui.setScreen(ChatScreen(line, false))

    /** A line that only you see. */
    fun tell(coded: String) = tell(Theme.paint(coded))

    fun tell(text: Component) {
        Minecraft
            .getInstance()
            .gui
            .chatListener()
            .handleSystemMessage(text, false)
    }

    /**
     * Sends [line], as a command when it starts with `/`. It needs a [OneActionPerPress]: one key or click is one line.
     * Faster than a person could do it, nothing is sent. Nothing else in Geode may send.
     */
    fun send(line: String) = send(line) { connection ->
        KeepMenuUntilLoaded.asked()
        if (line.startsWith("/")) connection.sendCommand(line.substring(1)) else connection.sendChat(line)
    }

    /** Does what a click on a piece of a line would do, under the same rule as [send]. */
    fun answer(click: ClickEvent) = when (click) {
        is ClickEvent.RunCommand -> {
            send("/" + click.command.removePrefix("/"))
        }

        is ClickEvent.Custom -> {
            send(click.id.toString()) {
                it.send(ServerboundCustomClickActionPacket(click.id, click.payload))
            }
        }

        else -> {
            false
        }
    }

    private fun send(line: String, how: (ClientPacketListener) -> Unit): Boolean {
        val connection = Minecraft.getInstance().player?.connection ?: return false
        if (!OneActionPerPress.take()) {
            check(!FabricLoader.getInstance().isDevelopmentEnvironment) { "nobody pressed a key for: $line" }
            log.error("Nobody pressed a key for it, not sent: {}", line)
            return false
        }
        val now = Dates.now()
        if (now - lastSent < FASTEST) {
            log.warn("Too fast, not sent: {}", line)
            return false
        }
        lastSent = now
        how(connection)
        return true
    }

    private const val FASTEST = 250L
}
