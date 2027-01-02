package dev.omega24.geode.game

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingPlaces
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * Who else has a key. Each key of ours goes through here, whether it stands in a setting or in `keys.json`. One that
 * acts only in an open menu clashes with nothing: the game does not hear its own keys there.
 */
object Keys {
    /** A key of ours that is no setting, and what it does. */
    class Used(val key: String, val what: String)

    var more: () -> List<Used> = { emptyList() }
        set(new) {
            field = new
            changed()
        }

    /** To list all settings costs too much to do it again and again, so only when a key can have changed. */
    private var isDue = true

    fun changed() {
        isDue = true
    }

    /** You walk and fight with these. A key of ours that takes one of them can kill you. */
    private val controls by lazy {
        with(Minecraft.getInstance().options) {
            listOf(keyUp, keyDown, keyLeft, keyRight, keyJump, keyShift, keySprint, keyAttack, keyUse) +
                listOf(keyDrop, keySwapOffhand, keyInventory, keyChat) + keyHotbarSlots
        }
    }
    private val told = HashSet<String>()

    /** What the game does with [key] when that must stay so: a key of ours does nothing there. */
    fun control(key: String) = controls.firstOrNull { key.isNotEmpty() && it.saveString() == key }?.let(::title)

    /** Why [key] cannot be the key of a setting of this [kind]; null when it can. */
    fun refusal(kind: Kind<*>, key: String) = if (acts(kind)) refusal(key) else null

    fun refusal(key: String) = control(key)?.let { "${name(key)} is bound to \"$it\"" }

    /** What else the game and other mods do with [key]. Keys for creative mode and debugging do nothing on a server. */
    fun mappings(key: String) = Minecraft.getInstance().options.keyMappings.filter {
        it.saveString() == key && it.category != KeyMapping.Category.CREATIVE &&
            it.category != KeyMapping.Category.DEBUG
    }

    /** All that has the key of [setting] too. */
    fun others(setting: Setting<*>): List<String> {
        if (!acts(setting.kind) || setting.shown.isEmpty()) return emptyList()
        return mappings(setting.shown).map(::title) +
            ours().filter { it.second !== setting && it.second.shown == setting.shown }.map { it.first } +
            more().filter { it.key == setting.shown }.map { it.what }
    }

    /** The settings that have a key which acts while you walk, each with its name. */
    fun ours() = Modules.all().filter { it.isOn }.flatMap { info ->
        info.settings.filter { acts(it.kind) }.map {
            "${SettingPlaces.title(it)} (${SettingPlaces.title(info.switch)})" to it
        }
    }

    fun title(mapping: KeyMapping): String = Component.translatable(mapping.name).string

    /** One that the game does not know stays as it is in the file. */
    fun name(key: String): String = Kind.Key
        .find(key)
        ?.displayName
        ?.string ?: key

    private fun acts(kind: Kind<*>) = kind is Kind.Key && !kind.inMenus

    /** A clash may stand in the file already, or come when you change the controls of the game. */
    internal fun start(scope: Scope) = with(scope) {
        changed()
        GameEvents.world.listen { changed() }
        var hadScreen = false
        GameEvents.tick.listen {
            val hasScreen = it.gui.screen() != null
            // The controls of the game and `keys.json` change in one.
            if (hadScreen && !hasScreen) changed()
            hadScreen = hasScreen
            if (!isDue || it.player == null || !Boards.place.inSkyBlock) return@listen
            isDue = false
            val all = ours().map { (what, setting) -> Used(setting.shown, what) } + more()
            val new = all.filter { one -> control(one.key) != null && told.add("${one.key} ${one.what}") }
            if (new.isNotEmpty()) {
                Chats
                    .tell(
                        "§cThese do nothing, choose another key: " +
                            new.joinToString { "§f${it.what}§c, ${refusal(it.key)}" },
                    )
            }
        }
    }
}
