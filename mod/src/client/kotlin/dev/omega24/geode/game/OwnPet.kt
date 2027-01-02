package dev.omega24.geode.game

import com.google.gson.JsonObject
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.PetLevels
import dev.omega24.geode.data.SkyItems
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.item.ItemStack

/**
 * The level of your pets past the highest one, for each profile. Only the pets menu tells their experience, so it is as
 * it was when you last had that open: the tab list says no more than `MAX LEVEL` for such a pet.
 */
object OwnPet {
    /** A pet of which [key] is the name with its rarity; [isOut] for the last one that the menu had as summoned. */
    private class KnownPet(val key: String, val past: PetLevels.Past, val isOut: Boolean)

    private val file = ProfileFile("pets.json")
    private lateinit var settings: Settings
    private var known = emptyList<KnownPet>()
    private var readFrom: Any? = null
    private var readWith: Any? = null
    private var stand: ArmorStand? = null
    private var tag: Component? = null
    private var shown = ""

    /** The level of your pet shows in another way now, though the tab list is the same. */
    val changed = Signal<String>()

    internal fun start(scope: Scope, settings: Settings) {
        this.settings = settings
        with(scope) {
            Menus.filled.listen(::read)
            GameEvents.tick.listen { game -> if ((game.player?.tickCount ?: 1) % LOOK == 0) look(game) }
        }
    }

    /** The level [written] of your pet with this [name], as you want to see it. The name has its colour. */
    fun level(written: String, name: String): String {
        val fitting = pets().filter { it.key == key(name) && "${it.past.highest}" == written }
        val one = fitting.distinctBy { it.past.level }.singleOrNull() ?: fitting.singleOrNull { it.isOut }
        return LevelWay.write(written, one?.past?.level, PetInfo.menuWay(settings))
    }

    private fun pets(): List<KnownPet> {
        val levels = SkyItems.catalog?.pets
        val json = file.json
        if (readFrom === json && readWith === levels) return known
        readFrom = json
        readWith = levels
        known = json.entrySet().filter { it.key != OUT }.mapNotNull { (id, pet) ->
            val of = pet.asJsonObject
            val rarity = Rarity.entries.find { it.name == of["rarity"].asString } ?: return@mapNotNull null
            val past = levels?.past(of["type"].asString, rarity, of["exp"].asDouble) ?: return@mapNotNull null
            KnownPet(of["name"].asString, past, id == json[OUT]?.asString)
        }
        return known
    }

    private fun read(menu: FilledMenu) {
        if (!TITLE.matches(menu.title)) return
        val seen = menu.slots.mapNotNull(::read)
        val out = menu.slots
            .firstOrNull(::isOut)
            ?.let(::read)
            ?.first
        if (seen.all { (id, pet) -> file.json[id] == pet } && (out == null || file.json[OUT]?.asString == out)) return
        file.change {
            seen.forEach { (id, pet) -> add(id, pet) }
            out?.let { addProperty(OUT, it) }
        }
        readFrom = null
    }

    /** Of one line at a time, as a pet at its highest level is done too. */
    private fun isOut(stack: ItemStack) =
        stack.lore.any { MenuItemState.of("", listOf(it)) == MenuItemState.CHOSEN }

    /** Its id and what matters of it; null for all that is no pet. */
    private fun read(stack: ItemStack): Pair<String, JsonObject>? {
        val info = PetInfo(stack.hidden ?: CompoundTag())
        val exp = info.text("exp").toDoubleOrNull() ?: return null
        val name = stack.hoverName.coded.substringAfter("] ")
        val rarity = Rarity.of(stack) ?: info.rarity(name) ?: return null
        val pet = JsonObject().apply {
            addProperty("name", key(name))
            addProperty("type", info.text("type"))
            addProperty("rarity", rarity.name)
            addProperty("exp", exp)
        }
        return info.text("uniqueId").ifEmpty { "${key(name)} $exp" } to pet
    }

    /** `§6Armadillo ✦` and `§6Armadillo` are the same pet, one with a skin. */
    private fun key(name: String) =
        name.getOrElse(name.indexOf('§') + 1) { ' ' } + name.plain.filter { it.isLetter() || it in " -" }.trim()

    private fun look(game: Minecraft) {
        val (written, name) = ScreenTextReader.tab
            .section("Pet")
            ?.lines
            ?.firstNotNullOfOrNull { line ->
                PET.find(line.plain)?.let { it.groupValues[1] to line.substringAfter("] ") }
            }
            ?: ("" to "")
        val level = level(written, name)
        if (level != shown) {
            shown = level
            Sidebars.changed()
            changed.send(level)
        }
        if (level == written) stand = null else findTag(game, written, name)
    }

    /**
     * Nothing on the line over a pet says whose it is. Yours has the name and the level of the one in your tab list, and
     * it follows you: of those it is the nearest, until it stays behind while another one is near.
     */
    private fun findTag(game: Minecraft, written: String, name: String) {
        val player = game.player ?: return
        val world = game.level ?: return

        fun isNear(stand: ArmorStand) = player.distanceToSqr(stand) < NEAR
        val mine = world
            .entitiesForRendering()
            .filterIsInstance<ArmorStand>()
            .filter { isOver(it, written, key(name)) }
        val nearest = mine.minByOrNull(player::distanceToSqr)?.takeIf(::isNear)
        stand = stand?.takeIf { it in mine && (isNear(it) || nearest == null) } ?: nearest
        tag = stand?.customName?.let { text ->
            TAG
                .find(text.string)
                ?.groups
                ?.get(1)
                ?.let { text.replace(mapOf(it.range to shown)) }
        }
    }

    private fun isOver(stand: ArmorStand, written: String, key: String): Boolean {
        val text = stand.customName?.takeIf { stand.isCustomNameVisible } ?: return false
        return TAG.find(text.string)?.groupValues?.get(1) == written && key(text.coded.substringAfter("] ")) == key
    }

    /** Puts the level on the line over your pet, each time that the game draws it. */
    fun show(entity: Entity, state: EntityRenderState) {
        if (entity === stand && state.nameTag != null) tag?.let { state.nameTag = it }
    }

    private const val OUT = "out"
    private const val LOOK = 10
    private const val NEAR = 16.0 * 16
    private val TITLE by HypixelValues.pattern("menus.pets")
    private val PET by HypixelValues.pattern("tab_list.pet")
    private val TAG by HypixelValues.pattern("mobs.pet")
}
