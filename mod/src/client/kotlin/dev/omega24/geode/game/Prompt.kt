package dev.omega24.geode.game

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import java.util.Optional

/**
 * A question in the chat that one click can answer with yes. The ideas, words and commands are from
 * ConfirmationPromptHelper of Skyblocker and ChatPromptFeature of CaribouStonks (both LGPL-3.0).
 */
class Prompt(private val now: () -> Long = Dates::now) {
    class Offer(val words: String, val click: ClickEvent)

    private var last: Offer? = null
    private var end = 0L

    /** What a click would say; null when nobody asks, or did so too long ago. */
    val answer get() = last?.takeIf { now() < end }

    /** Without a yes, only a question with one answer is clear; that can be in more than one piece. */
    fun read(line: Component) {
        if (METER in line.plain) return
        val answers = mutableListOf<Offer>()
        line.visit(
            { style, text ->
                val click = style.clickEvent
                if (click != null && isAnswer(click)) answers += Offer(text.plain.trim(), click)
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
        last = answers.firstOrNull { YES in it.words }
            ?: answers
                .takeIf { all -> all.distinctBy { it.click }.size == 1 }
                ?.let { all ->
                    Offer(all.joinToString("") { it.words }, all[0].click)
                }?.takeIf { NO !in it.words }
            ?: return
        end = now() + WAITS_MS
    }

    /** One press is one answer. */
    fun forget() {
        last = null
    }

    private fun isAnswer(click: ClickEvent) = when (click) {
        is ClickEvent.RunCommand -> COMMAND in click.command
        is ClickEvent.Custom -> CUSTOM in click.id.toString()
        else -> false
    }

    private companion object {
        val YES by HypixelValues.pattern("chat.prompt_yes")
        val NO by HypixelValues.pattern("chat.prompt_no")
        val COMMAND by HypixelValues.pattern("chat.prompt_command")
        val CUSTOM by HypixelValues.pattern("chat.prompt_custom")

        /** The line after a slayer boss has such a click as well, and asks nothing. */
        val METER by HypixelValues.pattern("chat.prompt_not")
        const val WAITS_MS = 10_000L
    }
}
