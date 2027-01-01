package dev.omega24.geode.game

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.plain
import dev.omega24.geode.core.readCount
import dev.omega24.geode.core.withoutSign
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * Items that came or went. [name] has `§` colours; [count] is negative for a loss. One that [isTurned] is not lost:
 * a compactor made another gain of it. One that [isMoved] was yours before: you put it in or took it out, or crafted it.
 * [stack] is the item itself where it is known: its name may have a reforge or stars that no list of items has.
 */
data class Gain(
    val name: String,
    val count: Int,
    val source: ChangeSource,
    val isTurned: Boolean = false,
    val isMoved: Boolean = false,
    val stack: ItemStack? = null,
) {
    enum class ChangeSource { INVENTORY, SACKS, SHARDS }

    val plainName get() = name.plain.withoutSign
}

/**
 * Watches the inventory and the sack messages. The rules are those of Skyblocker's ItemPickupWidget (LGPL-3.0):
 * nothing counts while a menu is open or just after a change of lobby, and the last slot is the SkyBlock menu.
 */
object InventoryChanges {
    val changed = Signal<Gain>()

    private var before: Map<String, Int>? = null
    private var stacks = emptyMap<String, ItemStack>()
    private var isDirty = false
    private var quietTicks = 0
    private val sackMoves = SackMoves()
    private val shardsOnce = ShardsOnce()

    internal fun start(scope: Scope) =
        with(scope) {
            GameEvents.packet.listen {
                if (it is ClientboundContainerSetSlotPacket || it is ClientboundContainerSetContentPacket ||
                    it is ClientboundSetPlayerInventoryPacket
                ) {
                    isDirty = true
                }
            }
            GameEvents.world.listen { pause(LOBBY_TICKS) }
            GameEvents.tick.listen(::update)
            Chats.heard.listen { message ->
                if (SWAP.containsMatchIn(message.plain)) pause(MENU_TICKS)
                sackMoves.chat(message.plain, Dates.now())
                shard(message.plain) { name -> SkyItems.catalog?.let { it.items[it.shard(name)]?.name } }
                    ?.let(::once)
                tell(sackMoves.mark(sacks(message.text), Dates.now()) { SkyItems.catalog?.parts(it).orEmpty() })
            }
        }

    private fun pause(ticks: Int) {
        before = null
        quietTicks = maxOf(quietTicks, ticks)
    }

    private fun update(game: Minecraft) {
        if (quietTicks > 0) quietTicks--
        val screen = game.gui.screen()
        if (screen != null) sackMoves.menu(Menus.title, Dates.now())
        // The server may send what a menu changed some time after it closed.
        if (screen != null && screen !is ChatScreen) pause(MENU_TICKS)
        if (quietTicks > 0) return
        if (before != null && !isDirty) return
        isDirty = false
        val now = HashMap<String, Int>()
        val seen = HashMap<String, ItemStack>()
        val inventory = game.player?.inventory ?: return
        for (slot in 0 until 36) {
            val stack = inventory.getItem(slot)
            // Slot 8 is the SkyBlock menu, or arrows while you hold a bow.
            if (slot == 8 || stack.isEmpty) continue
            val name = name(stack)
            now.merge(name, stack.count, Int::plus)
            seen[name] = stack
        }
        before?.let { old ->
            tell(compare(old, now).map { it.copy(stack = (seen[it.name] ?: stacks[it.name])?.copy()) })
        }
        before = now
        stacks = seen
    }

    /** All books have one name; what is in one stands in its lore. */
    private fun name(stack: ItemStack): String {
        val lore = if (stack.item === Items.ENCHANTED_BOOK) stack.get(DataComponents.LORE)?.lines() else null
        return lore?.map { it.coded }?.let(::enchantment) ?: stack.hoverName.coded
    }

    /** `Looting VI` out of the lore of a book. */
    fun enchantment(lore: List<String>) = lore.firstOrNull { ENCHANTMENT.matches(it.plain) }

    /**
     * A shard goes to the Hunting Box, so only the chat tells of it. [known] gives the name with its colours. The lines
     * are those of SkyHanni's AttributeShardsData (LGPL-2.1). `You have been given a …!` may be about anything.
     */
    fun shard(line: String, known: (String) -> String?): Gain? {
        val found = SHARDS.firstNotNullOfOrNull { it.find(line) } ?: return null
        val (counts, names) = found.groupValues
            .drop(1)
            .filter { it.isNotEmpty() }
            .partition { it.all(Char::isDigit) }
        val told = names.first()
        val name = told.removeSuffix(" Shard") + " Shard"
        val coded = known(name) ?: "§f$name".takeIf { name == told } ?: return null
        return Gain(coded, counts.firstOrNull()?.toInt() ?: 1, Gain.ChangeSource.SHARDS)
    }

    private fun tell(gains: List<Gain>) =
        turned(gains) { SkyItems.catalog?.compacted(it).orEmpty() }.forEach(::once)

    private fun once(gain: Gain) {
        shardsOnce.read(gain, Dates.now())?.let(changed::send)
    }

    /** Marks what went into another gain, over several steps too. [makes] says by name what is made of one thing. */
    fun turned(gains: List<Gain>, makes: (String) -> List<String>): List<Gain> {
        val came = gains.filter { it.count > 0 }.map { it.plainName }.toSet()
        if (came.isEmpty() || came.size == gains.size) return gains
        return gains.map { gain ->
            if (gain.count < 0 && leads(gain.plainName, came, makes)) gain.copy(isTurned = true) else gain
        }
    }

    private fun leads(from: String, to: Set<String>, makes: (String) -> List<String>): Boolean {
        val seen = linkedSetOf(from)
        var next = listOf(from)
        while (next.isNotEmpty()) {
            next = next.flatMap(makes).filter(seen::add)
            if (next.any(to::contains)) return true
        }
        return false
    }

    fun compare(before: Map<String, Int>, now: Map<String, Int>) =
        (before.keys + now.keys).mapNotNull { name ->
            val count = (now[name] ?: 0) - (before[name] ?: 0)
            if (count == 0) null else Gain(name, count, Gain.ChangeSource.INVENTORY)
        }

    /**
     * What is in the sacks now that was not before. The message counts what a compactor took out again as well,
     * so `+1,440` and `-1,440` of the same item is nothing. The items stand only in the text that shows when you
     * point at the message.
     */
    fun sacks(message: Component): List<Gain> {
        val counts = LinkedHashMap<String, Int>()
        hovers(message)
            .flatMap(SACK_LINE::findAll)
            .forEach {
                val (sign, count, name) = it.destructured
                // Here all names are yellow; the colour of most things in a sack is white.
                readCount(sign + count)?.let { moved -> counts.merge("§f" + name.plain, moved.toInt(), Int::plus) }
            }
        return counts.filterValues { it != 0 }.map { (name, count) -> Gain(name, count, Gain.ChangeSource.SACKS) }
    }

    /** A long list ends with how many other items there were, and does not name them. */
    fun isCut(message: Component) = hovers(message).any { OTHERS in it.plain }

    /** What the parts of a message of the sacks show; nothing for any other message. */
    private fun hovers(message: Component) = message.siblings
        .takeIf { message.string.startsWith("[Sacks]") }
        .orEmpty()
        .mapNotNull { (it.style.hoverEvent as? HoverEvent.ShowText)?.value()?.coded }
        .distinct()

    private val OTHERS by HypixelValues.pattern("sacks.others")
    private val SHARDS by HypixelValues.patterns("hunting.shards")
    private val ENCHANTMENT = Regex("""^[A-Z][A-Za-z' -]+ [IVXLC]+$""")
    private const val LOBBY_TICKS = 100
    private const val MENU_TICKS = 20

    // A loadout or a wardrobe set changes what you carry, and that is not a gain.
    private val SWAP = Regex("^You equipped ")
    private val SACK_LINE = Regex("""([+-])([\d,]+) ((?:§.)*.+?) (?:§.)*\(.+? Sack\)""")
}
