package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.grouped
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.Tooltip
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.lore
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack

private val FLOORS =
    listOf("the Entrance", "F1", "F2", "F3", "F4 or M1", "F5 or M2", "F6 or M3", "F7 or M4", "M5", "M6", "M7")
private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val OLD_DATE = DateTimeFormatter.ofPattern("M/d/yy h:mm a", Locale.ENGLISH)

/** More of what an item knows about itself, each for its section. Each line is after Skyblocker (LGPL-3.0). */
class Extras(private val options: Options, private val writer: Writer, private val museum: Museum) {
    fun always(tip: Tooltip, item: Item): List<Block> {
        val counters = listOfNotNull(
            if (options.hasQuality) quality(item.data) else null,
            if (options.hasColor && item.id.isNotEmpty()) color(tip.stack) else null,
            if (options.hasId && item.id.isNotEmpty()) "§8${item.id}" else null,
        ).map { Block(Section.METER, listOf(it)) }
        val since = date(item.data)?.let { Block(Section.DATE, listOf("§7Since §f$it"), isApart = false) }
        return counters + sources("always", tip, item) + others(tip.stack) + listOfNotNull(since)
    }

    /** What you can do with it. */
    fun advice(tip: Tooltip, item: Item): List<Block> {
        val bare = Item(listOf("") + tip.stack.lore, item.data)
        return missing(tip.stack) + sources("with Shift", tip, item) + writer.advice(bare, options)
    }

    private fun others(stack: ItemStack): List<Block> {
        val all = if (options.hasPlace) Owned.others(stack) else emptyList()
        if (all.isEmpty()) return emptyList()
        val places = all.take(MOST).map { "§7${it.name.replaceFirstChar(Char::uppercase)}: §f${grouped(it.count)}" }
        val sum = if (all.size > 1) listOf("§7All of these: §e${grouped(all.sumOf { it.count })}") else emptyList()
        return listOf(Block(Section.YOURS, listOf("§7You also have") + places + sum))
    }

    private fun missing(stack: ItemStack): List<Block> {
        if (!options.hasMuseum) return emptyList()
        museum.see(listOf(stack))
        return listOf(Block(Section.YOURS, listOf("§7Not in your museum"))).filter { museum.isMissing(stack) }
    }

    /** What the stats on it are made of. The numbers of the bare item and of the books are from the item data. */
    private fun sources(time: String, tip: Tooltip, item: Item): List<Block> {
        val items = SkyItems.catalog?.items
        if (options.sources != time || items == null) return emptyList()
        val books = item.enchants.mapNotNull { (id, level) -> items["${id.uppercase()};$level"]?.lore }
        val base = items[SkyItems.id(tip.stack)]?.lore.orEmpty()
        val lines = Sources.read(tip.lines.map { it.coded }, base, books, item.enchants["efficiency"] ?: 0)
        return if (lines.isEmpty()) emptyList() else listOf(Block(Section.ADVICE, lines))
    }

    private fun color(stack: ItemStack) =
        stack.get(DataComponents.DYED_COLOR)?.let { "§7Color §f#%06X".format(it.rgb() and 0xFFFFFF) }

    private fun quality(data: CompoundTag): String? {
        val boost = data.getIntOr("baseStatBoostPercentage", 0).takeIf { it > 0 } ?: return null
        val floor = FLOORS.getOrNull(data.getIntOr("item_tier", -1))?.let { " §7from $it" }.orEmpty()
        return "§7Quality ${if (boost == 50) "§6" else "§f"}$boost/50$floor"
    }

    /** Old items have it as a text. */
    private fun date(data: CompoundTag): String? {
        val time = data.getLong("timestamp").map(Instant::ofEpochMilli).orElse(null)
            ?: data.getString("timestamp").orElse(null)?.let {
                runCatching { LocalDateTime.parse(it, OLD_DATE).toInstant(ZoneOffset.UTC) }.getOrNull()
            }
        return time?.let { DATE.format(it.atZone(ZoneId.systemDefault())) }
    }

    private companion object {
        /** So many places; the sum has the others too. */
        const val MOST = 8
    }
}
