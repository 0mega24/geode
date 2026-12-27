package dev.omega24.geode.module.particles

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Particles"
    override val help = "Hides kinds of particles. Some show where something is, so nothing is hidden at first"

    override fun Scope.start() {
        val explosions by switch("explosions", "Hide explosions", false)
        val hits by switch("hits", "Hide hits, crits and hearts", false)
        val spells by switch("spells", "Hide potion and spell swirls", false)
        var others = emptySet<String>()

        fun read(text: String) {
            others = text
                .split(',')
                .map { it.trim().removePrefix("minecraft:") }
                .filter { it.isNotEmpty() }
                .toSet()
        }
        val list by setting("others", "Hide these too, with commas between", "", Kind.Text, ::read)
        read(list)
        look(Look::hidesParticle) { name: String ->
            (explosions && name in EXPLOSIONS) || (hits && name in HITS) || (spells && name in SPELLS) || name in others
        }
    }

    private companion object {
        val EXPLOSIONS = setOf("explosion", "explosion_emitter", "poof")
        val HITS = setOf("crit", "enchanted_hit", "damage_indicator", "sweep_attack")
        val SPELLS = setOf("effect", "instant_effect", "entity_effect", "witch")
    }
}
