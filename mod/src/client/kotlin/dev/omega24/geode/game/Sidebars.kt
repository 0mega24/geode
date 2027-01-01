package dev.omega24.geode.game

import dev.omega24.geode.core.Scope

/** Which module shows which kind of sidebar line, so that no line is on the screen twice. */
object Sidebars {
    private val owned = HashMap<SidebarLine.SidebarLineKind, Int>()

    /** Goes up each time an owner comes or leaves, and with each of the [gains]. */
    var version = 0
        private set

    /** What you got or lost a moment ago, by its name on the sidebar; the pickups count it when you want that. */
    var gains = emptyMap<String, String>()
        set(value) {
            if (field != value) version++
            field = value
        }

    /** The blocks of the tab list that a part of its own shows now, by their title. */
    var blocks = emptySet<String>()
        set(value) {
            if (field != value) version++
            field = value
        }

    /** What a card says is another now, though the game wrote nothing new. */
    fun changed() {
        version++
    }

    fun own(scope: Scope, vararg kinds: SidebarLine.SidebarLineKind) {
        kinds.forEach { owned.merge(it, 1, Int::plus) }
        version++
        scope.onStop {
            kinds.forEach { owned.computeIfPresent(it) { _, n -> if (n == 1) null else n - 1 } }
            version++
        }
    }

    fun isOwned(kind: SidebarLine.SidebarLineKind) = kind in owned
}
