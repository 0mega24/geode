package dev.omega24.geode.module.off

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.core.log
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents

/** One key for the game without Geode, and back. */
class Main : Module() {
    override val page = SettingsPage.SYSTEM
    override val title = "Toggle Geode"

    override fun Scope.start() {
        var isOff = false
        val key by setting("key", "Key", "key.keyboard.f12", Kind.Key)
        GameEvents.key.listen {
            if (it != key) return@listen
            isOff = !isOff
            Modules.runOnly(if (isOff) id else null)
            log.info("Geode is {}", if (isOff) "off" else "on")
            Chats.tell(if (isOff) "§7Geode is off. The same key starts it again" else "§7Geode is on")
        }
        onStop { if (isOff) Modules.runOnly(null) }
    }
}
