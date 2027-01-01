package dev.omega24.geode.hud

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingPlaces

/** One thing that you can do with a part over a menu. One that [asks] needs a second click, one that [stays] many. */
class PartAction(val name: String, val asks: Boolean = false, val stays: Boolean = false, val run: () -> Unit)

/** Each click takes the next choice. */
fun Setting<String>.turned(): PartAction {
    val all = (kind as Kind.Choice).choices
    return PartAction("${SettingPlaces.title(this)}: $value", stays = true) {
        value = all[(all.indexOf(value) + 1) % all.size]
    }
}
