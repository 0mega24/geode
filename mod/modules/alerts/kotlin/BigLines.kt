package dev.omega24.geode.module.alerts

import dev.omega24.geode.hud.Spring
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/** The big alerts that are up. The same one again is counted on its line, as in SkyHanni's TitleManager (LGPL-2.1). */
class BigLines {
    class Line(val coded: String, var end: Long) {
        var count = 1
            private set
        var text: Component = Theme.paint(coded)
            private set

        /** `RARE DROP!` and the like: lines of one kind are one list. */
        val kind = text.string.substringBefore(' ')
        val size = Spring(0.6f)
        val width get() = Minecraft.getInstance().font.width(text)

        fun again() {
            count++
            text = Theme.paint("$coded §7x$count")
        }
    }

    private val lines = mutableListOf<Line>()
    val all: List<Line> get() = lines

    /** False when it is up already; then it needs no sound of its own. All of its kind stay while more of it comes. */
    fun add(coded: String, end: Long): Boolean {
        val old = lines.firstOrNull { it.coded == coded }
        old?.again()
        val line = old ?: Line(coded, end).also(lines::add)
        for (other in lines) if (other.kind == line.kind) other.end = end
        if (lines.size > MOST) lines.removeFirst()
        return old == null
    }

    fun expire(now: Long) = lines.removeIf { it.end < now }

    private companion object {
        const val MOST = 6
    }
}
