package dev.omega24.geode.module.particles

import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import net.minecraft.core.registries.BuiltInRegistries

class Main : Module() {
    override val page = SettingsPage.LOOK
    override val title = "Particles"
    override val help = "Some particles show where things are"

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
        val list by setting("others", "More to hide", "", ListSetting("Add a particle", known = NAMES), ::read)
        read(list)
        look(WorldRenderTweaks::hidesParticle) { name: String ->
            (explosions && name in EXPLOSIONS) || (hits && name in HITS) || (spells && name in SPELLS) || name in others
        }
    }

    private companion object {
        val NAMES = BuiltInRegistries.PARTICLE_TYPE
            .keySet()
            .map { it.path }
            .sorted()
        val EXPLOSIONS = setOf("explosion", "explosion_emitter", "poof")
        val HITS = setOf("crit", "enchanted_hit", "damage_indicator", "sweep_attack")
        val SPELLS = setOf("effect", "instant_effect", "entity_effect", "witch")
    }
}
