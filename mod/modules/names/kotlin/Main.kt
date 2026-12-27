package dev.omega24.geode.module.names

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Names and your size"
    override val help = "Size of the names over heads, your own name and how large you see yourself"
    override val onByDefault get() = false

    override fun Scope.start() {
        val size by setting("size", "Size of names", 100, Kind.Number(50..200, 10, "%"))
        switch("own", "Your own name when you look from behind") { Look.hasOwnName = it }.let {
            Look.hasOwnName = it.value
        }
        val self by setting("self", "How large you see yourself", 100, Kind.Number(30..150, 10, "%"))
        look(Look::nameSize) { if (Boards.place.inSkyBlock) size / 100f else 1f }
        look(Look::ownSize) { if (Boards.place.inSkyBlock) self / 100f else 1f }
        onStop { Look.hasOwnName = false }
    }
}
