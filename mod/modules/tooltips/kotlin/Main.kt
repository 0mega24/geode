package dev.omega24.geode.module.tooltips

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.LevelWay
import dev.omega24.geode.game.MenuTips
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.PetInfo
import dev.omega24.geode.game.Tooltip
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.TallTooltip
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.Enchantment

/** Shift and Alt are the same on both sides. */
object Keys {
    fun isDown(key: String) = when {
        key.endsWith(".shift") -> Minecraft.getInstance().hasShiftDown()
        key.endsWith(".alt") -> Minecraft.getInstance().hasAltDown()
        else -> GameEvents.isDown(key)
    }

    fun name(key: String) = when {
        key.endsWith(".shift") -> "Shift"
        key.endsWith(".alt") -> "Alt"
        else -> InputConstants.getKey(key).displayName.string
    }
}

/** What a button of ours says. The item under the mouse can have a tooltip too, which is not drawn then. */
private class Words(private val options: Options, private val writer: Writer) {
    var tip: Tip? = null
        private set

    fun forget() {
        tip = null
    }

    fun take(said: Tooltip, sight: Sight) {
        if (!options.hasButtons) return forget()
        val now = tip ?: Tip(said.stack, null, writer, options).also { tip = it }
        now.lay(said.lines, sight)
        said.lines.clear()
        said.lines += now.shown
    }
}

/** The tooltips of items as cards of ours. */
class Main : Module() {
    private val enchants = Enchants.load()

    override fun Scope.start() {
        carry()
        val options = Options()
        val writer = Writer(enchants) { SkyItems.catalog }
        var last: Tip? = null
        var lastSlot: Int? = null
        val words = Words(options, writer)

        fun forget() {
            last = null
            words.forget()
        }
        options.all.forEach { follow(it, ::forget) }
        if (PetInfo.hasOwn(settings)) {
            val kind = Kind.Own(LevelWay.KIND) { PetInfo.tooltipWay(settings) }
            setting("petLevel", "", kind)
        }
        MenuTips.own(this, { !options.needsKeyForSet || Keys.isDown(options.adviceKey) })
        val museum = Museum()
        Menus.filled.listen { if (options.hasMuseum) museum.see(it.slots) }
        val extras = Extras(options, writer, museum)
        warm(options, writer, extras)
        learn()
        Theme.changed.listen { forget() }
        SkyItems.changed.listen {
            learn()
            last = null
        }
        Menus.tooltip.listen { tip ->
            if (tip.stack.isEmpty) return@listen words.take(tip, sight())
            val way = PetInfo.tooltipWay(settings)
            if (way != options.petLevel) last = null
            options.petLevel = way
            val isButton = tip.stack.hidden
                ?.getStringOr("id", "")
                .isNullOrEmpty()
            val slot = Menus.pointed?.index
            val isWanted = tip.lines.isNotEmpty() && (!isButton || (options.hasButtons && hasName(tip)))
            val isOurs = isWanted && (last?.from == tip.lines || isShort(tip))
            val now = when {
                !isOurs -> null
                lastSlot == slot && last?.let { isSame(it.stack, tip.stack) } == true -> last
                isButton -> Tip(tip.stack, null, writer, options)
                else -> read(tip, options, writer, extras)
            }
            last = now
            lastSlot = slot
            if (now == null) return@listen
            val (hasAlt, hasShift) = listOf(options.wholeKey, options.adviceKey).map { !isButton && Keys.isDown(it) }
            now.lay(tip.lines, sight(hasAlt, hasShift))
            tip.lines.clear()
            tip.lines += now.shown
        }
        val canScroll = { options.scrollStyle != "off" }
        TallTooltip.own(this, { options.percent(Size.STATS) }, canScroll) { graphics, texts, beside, x, y ->
            listOfNotNull(last, words.tip).any { it.draw(graphics, texts, beside, x, y) }
        }
    }

    private fun carry() = OldSettings.carry(settings.all())?.let {
        if (!settings.replace(it)) log.warn("The settings of the old tooltips do not fit and are not carried over")
    }

    /** The [option] has the value of its setting from now on. */
    private fun <T : Any> Scope.follow(option: Option<T>, changed: () -> Unit) {
        val setting = setting(option.id, option.value, option.kind) {
            option.value = it
            changed()
        }
        option.value = setting.value
    }

    private fun learn() = SkyItems.catalog?.let { enchants.learn(it.items.values) }

    /** The first card of all takes 30 ms. One of a sample while the world loads takes the most of it. */
    private fun Scope.warm(options: Options, writer: Writer, extras: Extras) {
        var isWarm = false
        GameEvents.world.listen {
            if (it == null || isWarm) return@listen
            isWarm = true
            Perf.meant { sample().let { tip -> read(tip, options, writer, extras).lay(tip.lines, sight()) } }
        }
    }

    private fun read(tip: Tooltip, options: Options, writer: Writer, extras: Extras): Tip {
        val game = own(tip.stack)
        val lines = tip.lines.map { clean(it.coded) }
        val item = Item(lines, tip.stack.hidden ?: CompoundTag(), game.keys, enchants.twice(game, tip.stack.lore))
        return Tip(tip.stack, item, writer, options, extras.always(tip, item), extras.advice(tip, item))
    }

    private fun sight(hasAlt: Boolean = false, hasShift: Boolean = false): Sight {
        val window = Minecraft.getInstance().window
        val room = TallTooltip.room(window.guiScaledHeight)
        return Sight(hasAlt, hasShift, Screen(window.guiScale, window.guiScaledWidth, room))
    }

    /** The server sends it again and again. */
    private fun isSame(old: ItemStack, new: ItemStack) = old === new || ItemStack.isSameItemSameComponents(old, new)

    /** Glass between buttons has none. */
    private fun hasName(tip: Tooltip) = tip.lines[0].plain.isNotBlank()

    /** Our patterns can not take a line without an end. The longest one of a real item has 56 letters. */
    private fun isShort(tip: Tooltip) = tip.lines.none { it.string.length > LONGEST }

    /** The lines of the game for the enchantments of [stack], each with the id. Hypixel leaves them on its items. */
    private fun own(stack: ItemStack): Map<String, String> {
        if (stack.get(DataComponents.TOOLTIP_DISPLAY)?.shows(DataComponents.ENCHANTMENTS) == false) return emptyMap()
        val all = stack.get(DataComponents.ENCHANTMENTS)?.entrySet().orEmpty()
        return all.associate { (enchant, level) ->
            val id = enchant.unwrapKey().map { it.identifier().path }.orElse("")
            Enchantment.getFullname(enchant, level).plain to id
        }
    }

    private companion object {
        const val LONGEST = 1000
    }
}
