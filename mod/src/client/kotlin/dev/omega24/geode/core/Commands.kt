package dev.omega24.geode.core

import com.mojang.brigadier.arguments.StringArgumentType
import dev.omega24.geode.hud.Theme
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal

/** `/geode ...`. Answers may have `§` colours. The words behind it are looked up when you type, so modules can add and remove them. */
object Commands {
    private class Word(val help: String, val run: (String) -> String)

    private val words = sortedMapOf<String, Word>()

    fun add(word: String, help: String, run: (String) -> String) {
        require(words.putIfAbsent(word, Word(help, run)) == null) { "/geode $word exists already" }
    }

    fun remove(word: String) {
        words.remove(word)
    }

    fun run(line: String): String {
        val word = line.substringBefore(' ')
        return words[word]?.run?.invoke(line.substringAfter(' ', "").trim())
            ?: words.entries.joinToString("\n") { "§b/geode ${it.key} §7${it.value.help}" }
    }

    internal fun register() =
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            val rest =
                argument("command", StringArgumentType.greedyString())
                    .suggests { _, builder ->
                        words.keys.filter { it.startsWith(builder.remaining) }.forEach(builder::suggest)
                        builder.buildFuture()
                    }.executes {
                        it.source.sendFeedback(Theme.paint(run(StringArgumentType.getString(it, "command"))))
                        1
                    }
            dispatcher.register(
                literal("geode").then(rest).executes {
                    it.source.sendFeedback(Theme.paint(run("")))
                    1
                },
            )
        }
}
