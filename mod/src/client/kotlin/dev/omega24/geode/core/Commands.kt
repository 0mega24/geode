package dev.omega24.geode.core

import com.mojang.brigadier.arguments.StringArgumentType
import dev.omega24.geode.hud.Theme
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource

/**
 * `/geode <thing> ...`, in the order of `/gamerule`: the thing first, then what to do with it. Without a value
 * it only tells. Answers may have `§` colours. Words are looked up when you type, so modules can come and go.
 */
object Commands {
    private class Word(val help: String, val next: (List<String>) -> List<String>, val run: (String) -> String)

    private val words = sortedMapOf<String, Word>()

    /** What `/geode` alone does; the settings screen sets it. */
    var open: () -> Unit = {}

    /** [next] says what may come behind the words that are typed already. */
    fun add(
        word: String,
        help: String,
        next: (List<String>) -> List<String> = { emptyList() },
        run: (String) -> String,
    ) {
        require(words.putIfAbsent(word, Word(help, next, run)) == null) { "/geode $word exists already" }
    }

    fun remove(word: String) {
        words.remove(word)
    }

    /** An answer that starts with `§c` is an error. */
    fun run(line: String): String {
        val word = line.substringBefore(' ')
        if (word == "help") return words.entries.joinToString("\n") { "§b/geode ${it.key} §7${it.value.help}" }
        return words[word]?.run?.invoke(line.substringAfter(' ', "").trim())
            ?: "§cUnknown: $word. §7See /geode help"
    }

    /** What can stand at the end of [line], where its last word may be half typed. */
    fun complete(line: String): List<String> {
        val typed = line.split(' ')
        val all =
            if (typed.size ==
                1
            ) {
                words.keys + "help"
            } else {
                words[typed[0]]?.next(typed.subList(1, typed.size - 1)).orEmpty()
            }
        return all.filter { it.startsWith(typed.last(), ignoreCase = true) }
    }

    private fun answer(source: FabricClientCommandSource, text: String): Int {
        val isError = text.startsWith("§c")
        if (isError) source.sendError(Theme.paint(text)) else source.sendFeedback(Theme.paint(text))
        return if (isError) 0 else 1
    }

    internal fun register() =
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            val rest =
                argument("thing", StringArgumentType.greedyString())
                    .suggests { _, builder ->
                        val last = builder.createOffset(builder.start + builder.remaining.lastIndexOf(' ') + 1)
                        complete(builder.remaining).forEach(last::suggest)
                        last.buildFuture()
                    }.executes { answer(it.source, run(StringArgumentType.getString(it, "thing").trim())) }
            dispatcher.register(
                literal("geode").then(rest).executes {
                    open()
                    1
                },
            )
        }
}
