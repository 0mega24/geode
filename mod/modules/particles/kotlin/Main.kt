package dev.omega24.geode.module.particles

import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.hud.Theme
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component

class Main : Module() {
    override val page = SettingsPage.LOOK
    override val title = "Particles"
    override val help = "Some particles show where things are"

    override fun Scope.start() {
        val explosions by switch("explosions", "Hide explosions", false)
        val hits by switch("hits", "Hide hits, crits and hearts", false)
        val spells by switch("spells", "Hide potion and spell swirls", false)
        var others = emptySet<String>()
        val last = LinkedHashSet<String>()

        fun read(text: String) {
            others = text
                .split(',')
                .map { it.trim().removePrefix("minecraft:") }
                .filter { it.isNotEmpty() }
                .toSet()
        }
        val list = setting("others", "More to hide", "", ROWS, ::read)
        read(list.value)
        look(WorldRenderTweaks::hidesParticle) { name: String ->
            last -= name
            last += name
            if (last.size > MOST) last -= last.first()
            (explosions && name in EXPLOSIONS) || (hits && name in HITS) || (spells && name in SPELLS) || name in others
        }
        command("last-particles", "the particles you just saw; a click hides one or brings it back") { name ->
            if (name.isEmpty()) {
                last.reversed().forEach { Chats.tell(line(it, it in others)) }
                return@command if (last.isEmpty()) "§7Nothing yet" else ""
            }
            val rows = ROWS.split(list.value)
            val rest = rows.filter { it.removePrefix("minecraft:") != name }
            val isHidden = rest.size == rows.size
            list.value = ROWS.join(if (isHidden) rows + name else rest)
            "§f$name §7" + if (isHidden) "is hidden" else "shows again"
        }
    }

    private fun line(name: String, isHidden: Boolean): Component {
        val click = ClickEvent.RunCommand("/geode last-particles $name")
        val button = Theme.paint(if (isHidden) " §8[§eshow§8]" else " §8[§ahide§8]").copy()
        return Component.empty().append(Theme.paint("§f$name")).append(button.withStyle { it.withClickEvent(click) })
    }

    private companion object {
        const val MOST = 12
        val ROWS = ListSetting("Add a particle")
        val EXPLOSIONS = setOf("explosion", "explosion_emitter", "poof")
        val HITS = setOf("crit", "enchanted_hit", "damage_indicator", "sweep_attack")
        val SPELLS = setOf("effect", "instant_effect", "entity_effect", "witch")
    }
}
