package dev.omega24.geode.ui

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting

/** What you did in the Move HUD screen, to take it back and to do it again. [all] is what it can change now. */
class EditorSteps(private val all: () -> List<Setting<*>>) {
    private class Changed(val setting: Setting<*>, val old: String, val new: String)

    private class Done(val series: Any, val all: List<Changed>)

    private val done = ArrayDeque<Done>()
    private val undone = ArrayDeque<Done>()

    /** How all was before the step that is open now. */
    private var before: Map<Setting<*>, String>? = null
    private var series = Any()

    /** What comes now is a step of its own; what comes after it without another pause belongs to it. */
    fun pause() {
        series = Any()
    }

    /** Opens a step, for what goes on until the mouse is up. */
    fun begin() {
        if (before == null) before = all().filter { it.kind !is Kind.Fold }.associateWith { it.shown }
    }

    /** True when something is different now. */
    fun end(): Boolean {
        val old = before ?: return false
        before = null
        val new =
            old.filter { (setting, text) -> setting.shown != text }.map { Changed(it.key, it.value, it.key.shown) }
        if (new.isEmpty()) return false
        undone.clear()
        val last = done.lastOrNull()?.takeIf { it.series === series }
        if (last != null) done.removeLast()
        val both = (last?.all.orEmpty() + new)
            .groupBy { it.setting }
            .map { (setting, all) -> Changed(setting, all.first().old, all.last().new) }
            .filter { it.old != it.new }
        // Larger and smaller again is nothing to take back.
        if (both.isNotEmpty()) done += Done(series, both)
        return true
    }

    /** A step of its own, or a piece of the one that is open. */
    fun <T> change(run: () -> T): T {
        if (before != null) return run()
        begin()
        return run().also { end() }
    }

    fun undo() {
        before = null
        pause()
        val step = done.removeLastOrNull() ?: return
        step.all.forEach { it.setting.set(it.old) }
        undone += step
    }

    fun redo() {
        before = null
        pause()
        val step = undone.removeLastOrNull() ?: return
        step.all.forEach { it.setting.set(it.new) }
        done += step
    }
}
