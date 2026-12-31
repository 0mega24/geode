package dev.omega24.geode.module.sounds

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundSource
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

class Main : Module() {
    override val page = SettingsPage.ALERTS
    override val title = "Sounds"
    override val help = "/geode last-sounds"

    override fun Scope.start() {
        val foraging by switch("foraging", "Mute phantoms and falling trees", false)
        var list: Loudness
        val text = setting("muted", "Mute or change the volume", "", Loudness.ROWS) {
            list = Loudness(it)
            refresh()
        }
        list = Loudness(text.value)
        look(WorldRenderTweaks::loudness) { name: String ->
            if (foraging && Boards.place.island in FORESTS &&
                NOISE.any(name::startsWith)
            ) {
                0f
            } else {
                list.of(name, Boards.place.island)
            }
        }
        Boards.placeChanged.listen { refresh() }
        onStop(::refresh)
        command("last-sounds", "the sounds you just heard, with what was there; a click mutes one") {
            val heard = WorldRenderTweaks.lastSounds.entries.reversed()
            heard.forEach { (name, at) -> Chats.tell(line(name, source(at))) }
            if (heard.isEmpty()) "§7Nothing yet" else ""
        }
        command("volume", "of a sound in percent, such as entity.phantom 30; 100 is as usual") { words ->
            val (name, percent) = words.substringBeforeLast(' ') to words.substringAfterLast(' ', "").toIntOrNull()
            if (percent == null || !Loudness.ROWS.read(name).isRead) return@command "§7/geode volume entity.phantom 30"
            val others = Loudness.ROWS.split(text.value).filter { Loudness.ROWS.read(it).first != name }
            text.value = Loudness.ROWS.join(others + if (percent == 100) "" else "$name ${percent.coerceIn(0, 200)}%")
            "§f$name §7plays at §f${percent.coerceIn(0, 200)}%"
        }
    }

    /** Music that plays keeps its volume until somebody asks for it again. */
    private fun refresh() = Minecraft.getInstance().soundManager.refreshCategoryVolume(SoundSource.MASTER)

    /** The mob, or else the block, where a sound came from; empty for one that has no place. */
    private fun source(at: Vec3): String {
        val level = Minecraft.getInstance().level ?: return ""
        val mob = level.getEntities(null, AABB.ofSize(at, 1.0, 1.0, 1.0)).minByOrNull { it.distanceToSqr(at) }
        if (mob != null) return mob.type.description.string
        val block = level.getBlockState(BlockPos.containing(at))
        return if (block.isAir) "" else block.block.name.string
    }

    private fun line(name: String, source: String): Component {
        val line = Component.empty().append(Theme.paint("§f$name" + if (source.isEmpty()) "" else " §7$source"))
        for ((word, percent) in listOf("mute" to 0, "half" to 50, "louder" to 200, "usual" to 100)) {
            val click = ClickEvent.RunCommand("/geode volume $name $percent")
            line.append(Theme.paint(" §8[§a$word§8]").copy().withStyle { it.withClickEvent(click) })
        }
        return line
    }

    private companion object {
        val FORESTS = setOf("The Park", "Moonglade Marsh", "Torrhus Canyon")

        // The falling tree is the sound of a creaking (SkyHanni, MuteTreeSounds).
        val NOISE = listOf("entity.phantom.", "entity.creaking.death")
    }
}
