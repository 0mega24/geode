package dev.omega24.geode.module.menu

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.omega24.geode.core.Dates
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.SavedItems
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import net.minecraft.client.Minecraft
import net.minecraft.client.entity.ClientMannequin
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack

/** The pages of your sets, the tiers of your trees and the items in them, for each profile, from the last time that you had them open. */
class Outfits {
    private val file = ProfileFile("outfits.json")
    private var readFrom: Any? = null
    private val pages = HashMap<String, Map<Int, List<ItemStack>>>()
    private var byName: Map<String, ItemStack>? = null

    private fun check() {
        if (readFrom === file.json) return
        readFrom = file.json
        pages.clear()
        byName = null
    }

    /** The [SLOTS] items of each page that you have seen: a row of helmets, one of chestplates and so on. */
    fun pages(kind: String): Map<Int, List<ItemStack>> {
        check()
        return pages.getOrPut(kind) {
            val saved = file.json[kind] as? JsonObject ?: return@getOrPut emptyMap()
            saved.entrySet().associate { (page, items) -> page.toInt() to items.asJsonArray.map(SavedItems::read) }
        }
    }

    /** How many sets have something in them. */
    fun count(kind: String) = pages(kind).values.sumOf { items ->
        (0 until COLUMNS).count { column -> (column until items.size step COLUMNS).any { !items[it].isEmpty } }
    }

    /** How long ago you had it open, or null. */
    fun age(kind: String) = (file.json[SEEN] as? JsonObject)?.get(kind)?.asLong?.let { Dates.now() - it }

    fun read(menu: FilledMenu) {
        if (menu.title in Tree.TIERS) {
            val rows = Tree.rows(menu.slots)
            return keep(
                menu.title,
                rows.mapValues { (_, row) -> menu.slots.subList(row * 9, row * 9 + 8).map(ItemStack::copy) },
            )
        }
        val (page, kind) = PAGE.find(menu.title)?.destructured ?: return
        val new = when (kind) {
            ARMOR, EQUIPMENT -> menu.slots.take(SLOTS).map { if (isPane(it)) ItemStack.EMPTY else it.copy() }
            LOADOUTS -> NOW.map { menu.slots[it].copy() }
            PETS -> menu.slots.filter { "[Lvl " in it.plainName }.map(::light)
            else -> return
        }
        val old = pages(kind)[page.toInt()].orEmpty()
        // What a loadout wears now is worth keeping when you have changed to another one.
        val all = if (kind == LOADOUTS) merge(old, new) else new
        keep(kind, mapOf(page.toInt() to all))
        if (kind == LOADOUTS) readCards(menu, page.toInt())
        // A menu fills in several steps; a minute is near enough.
        if ((age(kind) ?: Long.MAX_VALUE) > MINUTE) {
            file.change {
                val times = get(SEEN) as? JsonObject ?: JsonObject().also { add(SEEN, it) }
                times.addProperty(kind, Dates.now())
            }
        }
    }

    /** A loadout of yours, with its [number] over all pages. */
    class Card(val number: Int, val stack: ItemStack, val isWorn: Boolean)

    /** Those with something in them, as the menu showed them last. */
    val cards: List<Card>
        get() {
            val worn = file.json[WORN]?.asInt
            return pages(CARDS)
                .toSortedMap()
                .flatMap { (page, items) ->
                    items.mapIndexed { i, stack -> Card(number(page, i), stack, number(page, i) == worn) }
                }.filterNot { it.stack.isEmpty }
        }

    /**
     * The loadout that you asked for in the inventory. Its menu marks it for as long as it takes to click it. Below 0
     * it is a slot of that menu.
     */
    var wanted = 0
        get() = if (Dates.now() < wantedUntil) field else 0
        set(new) {
            field = new
            wantedUntil = Dates.now() + MINUTE / 2
        }
    private var wantedUntil = 0L

    private fun readCards(menu: FilledMenu, page: Int) {
        val all = Loadouts.PLACES.map { menu.slots[it] to Loadout(menu.slots[it].lore) }
        keep(CARDS, mapOf(page to all.map { (stack, set) -> if (set.isEmpty) ItemStack.EMPTY else light(stack) }))
        val worn = all.indexOfFirst { (_, set) -> set.isWorn }.takeIf { it >= 0 } ?: return
        if (file.json[WORN]?.asInt != number(page, worn)) file.change { addProperty(WORN, number(page, worn)) }
    }

    private fun number(page: Int, place: Int) = (page - 1) * Loadouts.PLACES.size + place + 1

    private fun keep(kind: String, seen: Map<Int, List<ItemStack>>) {
        val old = pages(kind)
        val new = seen.filterNot { (page, items) ->
            val before = old[page].orEmpty()
            before.size == items.size && before.indices.all { ItemStack.matches(before[it], items[it]) }
        }
        if (new.isEmpty()) return
        file.change {
            val saved = get(kind) as? JsonObject ?: JsonObject().also { add(kind, it) }
            for ((page, items) in new) {
                saved.add("$page", JsonArray().apply { items.map(SavedItems::write).forEach(::add) })
            }
        }
        pages[kind] = old + new
        byName = null
    }

    private fun merge(old: List<ItemStack>, new: List<ItemStack>): List<ItemStack> {
        val items = new.filterNot { it.isEmpty || isPane(it) }.map { if ("[Lvl " in it.plainName) light(it) else it }
        val names = items.map { it.plainName }.toSet()
        return (old.filterNot { it.plainName in names } + items).takeLast(MOST)
    }

    /** A pet has more text than all the rest, and nobody reads it here. */
    private fun light(stack: ItemStack) = stack.copy().apply { remove(DataComponents.LORE) }

    /**
     * A loadout tells only names. The item is one of those that you have seen, or else the plain one from the item
     * data, whose name has no reforge in front.
     */
    fun named(name: String): ItemStack {
        check()
        if (name == "None") return ItemStack.EMPTY
        val seen = byName ?: listOf(LOADOUTS, ARMOR, EQUIPMENT, PETS)
            .flatMap { pages(it).values.flatten() }
            .filterNot(ItemStack::isEmpty)
            .associateBy { it.plainName }
            .also { byName = it }
        seen[name]?.let { return it }
        val id = guesses(name).firstNotNullOfOrNull { SkyItems.catalog?.idOf(it) } ?: return ItemStack.EMPTY
        return SkyItems.stack(id)
    }

    companion object {
        const val ARMOR = "Armor Sets"
        const val EQUIPMENT = "Equipment Sets"
        const val LOADOUTS = "Loadouts"
        private const val PETS = "Pets"
        const val SLOTS = 36
        private const val COLUMNS = 9
        private const val SEEN = "seen"
        private const val CARDS = "Loadout names"
        private const val WORN = "worn loadout"
        private const val MINUTE = 60_000L
        private const val MOST = 80
        val PAGE by HypixelValues.pattern("menus.page_and_name")

        /** Where the menu of the loadouts shows what you wear: equipment, armour and the pet. */
        private val NOW = listOf(10, 19, 28, 37, 11, 20, 29, 38, 21)
        private val LEVEL = Regex("""^\[Lvl \d+] """)
        private val SIGNS = Regex("""[^\w' -]""")

        fun isPane(stack: ItemStack) = "glass_pane" in stack.item.descriptionId

        /** `✿ Light Glossy Mineral Boots`, `Glossy Mineral Boots`, `Mineral Boots` and `Boots`. */
        fun guesses(name: String): List<String> {
            val isPet = LEVEL.containsMatchIn(name)
            val words = name
                .replace(LEVEL, "")
                .replace(SIGNS, "")
                .trim()
                .split(' ')
            if (isPet) return listOf(words.joinToString(" ") + " Pet")
            return words.indices.map { words.drop(it).joinToString(" ") }
        }
    }
}

/** You, in other clothes. After DisplayEntityPlayer of SkyCubed (MIT). */
class Doll(level: ClientLevel, private val player: LocalPlayer, private val armor: List<ItemStack>) :
    ClientMannequin(level, Minecraft.getInstance().playerSkinRenderCache()) {
    init {
        // The game wants a number for each entity; those of a server are never negative.
        id = nextId--
    }

    override fun getItemBySlot(slot: EquipmentSlot): ItemStack = when (slot) {
        EquipmentSlot.HEAD -> armor.getOrNull(0)
        EquipmentSlot.CHEST -> armor.getOrNull(1)
        EquipmentSlot.LEGS -> armor.getOrNull(2)
        EquipmentSlot.FEET -> armor.getOrNull(3)
        else -> null
    } ?: ItemStack.EMPTY

    override fun getSkin() = player.skin

    override fun shouldShowName() = false

    override fun belowNameDisplay(): Component? = null

    /** All numbers are places on the screen. It looks at the mouse. */
    fun draw(graphics: GuiGraphicsExtractor, at: ScreenRectangle, mouseX: Int, mouseY: Int) =
        InventoryScreen.extractEntityInInventoryFollowsMouse(
            graphics,
            at.left(),
            at.top(),
            at.right(),
            at.bottom(),
            // In the inventory of the game it is 30 for a field of 49 by 70.
            minOf(at.width() * 30 / 46, at.height() * 30 / 68),
            0.0625f,
            mouseX.toFloat(),
            mouseY.toFloat(),
            this,
        )

    private companion object {
        var nextId = -1000
    }
}
