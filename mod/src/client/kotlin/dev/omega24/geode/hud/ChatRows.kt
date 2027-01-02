package dev.omega24.geode.hud

/** How many rows the messages take in the open chat. */
internal object ChatRows {
    /** As high as the messages that show need, with what stands above the boxes, up to [most]. */
    fun height(most: Int): Int {
        val row = ChatBox.rowHeight
        val lower = need(ofUpper = false)
        if (ChatBox.hasBoxes) return minOf(most, lower + need(ofUpper = true) + ChatBox.names)
        return minOf(most / row * row, lower).coerceAtLeast(row)
    }

    /**
     * What the lower box has of [all] the height: two of five lines, and in the open chat also what the others leave. Over
     * the game the other box must not jump when a line of people fades.
     */
    fun ofPeople(all: Int): Int {
        val most = maxOf(2 * ChatBox.LINE, all * 2 / 5 / ChatBox.LINE * ChatBox.LINE)
        if (!ChatBox.isOpen) return most
        return minOf(need(ofUpper = false), maxOf(most, all - ChatBox.names - need(ofUpper = true)))
    }

    private fun need(ofUpper: Boolean) = ChatBox.rows(ofUpper).coerceAtLeast(1) * ChatBox.rowHeight
}
