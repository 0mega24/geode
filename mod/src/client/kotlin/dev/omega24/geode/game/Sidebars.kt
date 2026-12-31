package dev.omega24.geode.game

import dev.omega24.geode.core.Scope

/** Which module shows which kind of sidebar line, so that no line is on the screen twice. */
object Sidebars {
    private val owned = HashMap<SidebarLine.SidebarLineKind, Int>()

    /** Goes up each time an owner comes or leaves. */
    var version = 0
        private set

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
