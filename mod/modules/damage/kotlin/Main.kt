package dev.omega24.geode.module.damage

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket
import net.minecraft.world.entity.decoration.ArmorStand

/** Hypixel shows damage as the name of an armor stand. After CompactDamage of Skyblocker (LGPL-3.0). */
class Main : Module() {
    override val page = SettingsPage.WORLD
    override val title = "Damage numbers"
    override val help = "12,345,678 as 12.3M"
    override val onByDefault get() = false

    override fun Scope.start() {
        val style by setting("style", "Damage numbers", "short", Kind.Choice(listOf("short", "hidden")))
        GameEvents.packet.listen { packet ->
            if (packet !is ClientboundSetEntityDataPacket || !Boards.place.inSkyBlock) return@listen
            val stand = Minecraft.getInstance().level?.getEntity(packet.id) as? ArmorStand ?: return@listen
            if (!stand.isInvisible || !stand.isCustomNameVisible) return@listen
            val name = stand.customName ?: return@listen
            val shown = Splash.shorten(name.coded) ?: return@listen
            if (style == "hidden") stand.isCustomNameVisible = false else stand.customName = Theme.paint(shown)
        }
    }
}

object Splash {
    // A crit has a sign on both sides; the last sign is for damage of a special kind.
    private val DAMAGE by HypixelValues.pattern("mobs.damage")
    private val CODE = Regex("§(.)")

    /** Null for a name that is not damage. [coded] has `§` colours; a crit has another one for each digit. */
    fun shorten(coded: String): String? {
        val (left, digits, right, kind) = DAMAGE.find(coded.replace(CODE, ""))?.destructured ?: return null
        val number = short(digits.replace(",", "").toDoubleOrNull() ?: return null)
        if (left.isEmpty()) {
            val color = CODE.find(coded)?.value ?: "§7"
            return "$color$number$kind"
        }
        val text = "$left$number$right"
        return text.mapIndexed { i, sign -> "§${CRIT[i * CRIT.length / text.length]}$sign" }.joinToString("") + kind
    }

    private const val CRIT = "fe6c"
}
