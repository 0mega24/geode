package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.game.Tooltip
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** More of what an item knows about itself. Each line is after Skyblocker (LGPL-3.0). */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Item tooltips"
    override val help = "Enchants coloured by level, missing enchants while you hold Shift, and what the item hides"

    private val enchants = Enchants.load()

    /** What does not change while you point at the item. */
    private class Read(
        val stack: ItemStack,
        val colored: Map<String, Component>,
        val more: List<Component>,
        val missing: List<Component>,
    )

    override fun Scope.start() {
        val colors by switch("colors", "Colour enchants by level")
        val missing by switch("missing", "Missing enchants while you hold Shift")
        val growing by switch("growing", "Progress of enchants that grow with use")
        val quality by switch("quality", "Quality of dungeon items")
        val date by switch("date", "The day you got it")
        val color by switch("color", "Colour of dyed armor")
        val museum by switch("museum", "What you have not given to the museum", false)
        val id by switch("id", "SkyBlock id", false)
        val scroll by switch("scroll", "Tall tooltips start at the top and scroll")
        val given = Museum()
        Menus.filled.listen { if (museum) given.see(it.slots) }
        TallTooltip.own(this) { scroll }
        var last: Read? = null

        fun read(tip: Tooltip): Read {
            val data = tip.stack.hidden ?: CompoundTag()
            val on = data.getCompoundOrEmpty("enchantments").let { all ->
                all.keySet().associateWith { all.getIntOr(it, 0) }
            }
            // The game mixes its own colour into the lines of a tooltip, so only their text is the same.
            val colored = if (on.isEmpty()) {
                emptyMap()
            } else {
                tip.stack
                    .get(DataComponents.LORE)
                    ?.lines()
                    .orEmpty()
                    .mapNotNull { line -> enchants.color(line.coded)?.let { line.plain to Theme.paint(it) } }
                    .toMap()
            }
            val more = buildList {
                if (growing) addAll(enchants.growing(on) { key -> data.getInt(key).orElse(null) })
                if (quality) quality(data)?.let(::add)
                if (date) date(data)?.let { add("§7Since §f$it") }
                if (color && data.getStringOr("id", "") != "") {
                    tip.stack.get(DataComponents.DYED_COLOR)?.let {
                        add("§7Colour §f#%06X".format(it.rgb() and 0xFFFFFF))
                    }
                }
                if (museum) {
                    given.see(listOf(tip.stack))
                    if (given.isMissing(tip.stack)) add("§7Not in your museum")
                }
                if (id) data.getStringOr("id", "").takeIf { it.isNotEmpty() }?.let { add("§8$it") }
            }
            val without =
                type(tip.stack)
                    ?.takeIf { on.isNotEmpty() }
                    ?.let { enchants.missing(it, on.keys, tip.stack.lore) }
                    .orEmpty()
            return Read(
                tip.stack,
                colored,
                more.map(Theme::paint),
                without.chunked(3).mapIndexed { i, names ->
                    Theme.paint((if (i == 0) "§cMissing: §7" else "§7") + names.joinToString(", "))
                },
            )
        }
        Theme.changed.listen { last = null }
        Menus.tooltip.listen { tip ->
            val read = last?.takeIf { it.stack === tip.stack } ?: read(tip).also { last = it }
            if (colors && read.colored.isNotEmpty()) tip.lines.replaceAll { read.colored[it.plain] ?: it }
            tip.lines += read.more
            if (missing && Minecraft.getInstance().hasShiftDown()) tip.lines += read.missing
        }
    }

    /** `LEGENDARY DUNGEON SWORD` is a sword; what comes behind the rarity is the kind. */
    private fun type(stack: ItemStack) = stack.lore.asReversed().firstNotNullOfOrNull { line ->
        TYPE
            .find(line.trim())
            ?.groupValues
            ?.get(1)
            ?.replace(' ', '_')
    }

    private fun quality(data: CompoundTag): String? {
        val boost = data.getIntOr("baseStatBoostPercentage", 0).takeIf { it > 0 } ?: return null
        val floor = FLOORS.getOrNull(data.getIntOr("item_tier", -1))?.let { " §7from $it" }.orEmpty()
        return "§7Quality ${if (boost == 50) "§6" else "§f"}$boost/50$floor"
    }

    private fun date(data: CompoundTag): String? {
        val time = data.getLong("timestamp").map { Instant.ofEpochMilli(it) }.orElse(null)
            ?: data.getString("timestamp").orElse(null)?.let {
                runCatching { LocalDateTime.parse(it, OLD_DATE).toInstant(ZoneOffset.UTC) }.getOrNull()
            }
        return time?.let { DATE.format(it.atZone(ZoneId.systemDefault())) }
    }

    private companion object {
        val TYPE = Regex(
            """^(?:a )?(?:SHINY )?(?:VERY )?(?:COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|SPECIAL) (?:DUNGEON )?([A-Z ]+?)(?: a)?$""",
        )
        val FLOORS =
            listOf("the Entrance", "F1", "F2", "F3", "F4 or M1", "F5 or M2", "F6 or M3", "F7 or M4", "M5", "M6", "M7")
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
        val OLD_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d/yy h:mm a", Locale.ENGLISH)
    }
}
