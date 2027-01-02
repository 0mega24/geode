package dev.omega24.geode.hud

import net.minecraft.client.Minecraft

/**
 * How many rows the messages take in the open chat. Those of all tabs count, so the tabs keep their place from one to the
 * next.
 */
internal object ChatRows {
    private var known: List<Any?>? = null
    private var people = 0
    private var others = 0

    /** The next one counts anew, for letters that are not as wide as before. */
    fun forget() {
        known = null
    }

    /** As high as the messages need, with what stands above the boxes, up to [most]. */
    fun height(most: Int): Int {
        val row = ChatBox.rowHeight
        val rows = most / row
        count(rows)
        if (ChatBox.hasBoxes) {
            return minOf(most, (people.coerceAtLeast(1) + others.coerceAtLeast(1)) * row + ChatBox.names)
        }
        return minOf(rows, people + others).coerceAtLeast(1) * row
    }

    /**
     * What the lower box has of [all] the height: two of five lines, and in the open chat also what the others leave. Over
     * the game the other box must not jump when a line of people fades.
     */
    fun ofPeople(all: Int): Int {
        val most = maxOf(2 * ChatBox.LINE, all * 2 / 5 / ChatBox.LINE * ChatBox.LINE)
        if (!ChatBox.isOpen) return most

        fun need(ofUpper: Boolean) = ChatBox.rows(ofUpper).coerceAtLeast(1) * ChatBox.rowHeight
        return minOf(need(ofUpper = false), maxOf(most, all - ChatBox.names - need(ofUpper = true)))
    }

    /** Asked for many times in a frame, so it is counted again only after a change. */
    private fun count(most: Int) {
        val all = ChatBox.messages
        val hasBoxes = ChatBox.hasBoxes
        val now =
            listOf(all.size, all.firstOrNull(), ChatBox.wide, ChatBox.fits, ChatBox.hidden, hasBoxes, most)
        if (known == now) return
        known = now
        people = 0
        others = 0
        for (message in all) {
            val isPerson = ChatBox.source(message) == ChatBox.Source.PLAYERS
            if ((if (hasBoxes) minOf(people, others) else people + others) >= most) return
            if ((if (isPerson) people else others) >= most || ChatBox.hides(message)) continue
            val rows = rowsOf(ChatBox.mark(message)) { it.splitLines(Minecraft.getInstance().font, ChatBox.wide) }.size
            if (isPerson) people += rows else others += rows
        }
    }
}
