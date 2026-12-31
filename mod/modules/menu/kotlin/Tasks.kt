package dev.omega24.geode.module.menu

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.MenuKey
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.item.ItemStack

/** The menu of the commissions: a key for each to claim it, and how to do it. */
object Tasks {
    const val MENU = "Commissions"
    private val NAME by HypixelValues.pattern("menus.commission")
    private val KEY = Regex("""^key\.keyboard\.([1-4])$""")

    /** The number that Hypixel gave it, or null for another thing. */
    fun number(stack: ItemStack) = number(stack.plainName)

    fun number(name: String) = name
        .takeIf(NAME::matches)
        ?.substringAfter('#')
        ?.substringBefore(' ')
        ?.toInt()

    /**
     * The key is used up also when there is nothing to claim: the game would send the slot under the mouse, which may
     * be another commission. While the server still has your last claim, the next one waits.
     */
    fun press(press: MenuKey) {
        if (press.menu != MENU) return
        val number = KEY
            .find(press.key)
            ?.groupValues
            ?.get(1)
            ?.toInt() ?: return
        press.isUsed = true
        val menu = (Minecraft.getInstance().gui.screen() as? AbstractContainerScreen<*>)?.menu ?: return
        if (!menu.carried.isEmpty) return
        menu.slots
            .firstOrNull { number(it.item) == number && MenuItemState.of(it.item) == MenuItemState.CLAIM }
            ?.let { Menus.click(it.index) }
    }

    /** For the thing under the mouse; null when it is no commission or we know no more than Hypixel says. */
    fun tip(stack: ItemStack): String? {
        if (number(stack) == null || MenuItemState.of(stack) == MenuItemState.CLAIM) return null
        val lore = stack.lore
        return tip(lore.getOrNull(lore.indexOf("") + 1).orEmpty().trim())
    }

    fun tip(commission: String) = TIPS.firstOrNull { (words, _) -> words.containsMatchIn(commission) }?.second

    /**
     * The first that fits. Places, what counts and the colours of glass are from the task tips of NotEnoughUpdates
     * (LGPL-3.0), the blocks of mithril from PickobulusHelper of Skyblocker (LGPL-3.0), the rest is recorded.
     */
    private val TIPS = listOf(
        "^First Event$" to "Any mining event counts",
        "Raffle|^Goblin Raid" to "Only during the event. The boss bar says where",
        "^2x " to "Only while the event runs. Mithril gives the powder",
        "Titanium" to "Smooth white stone in the walls of mithril",
        "Mithril" to "Gray and light blue wool, prismarine, cyan terracotta",
        "Glacite Walker" to "At the Great Ice Wall",
        "Golden Goblin|Elusive Goblin" to "They come anywhere. The chat says when",
        "Goblin Slayer" to "Goblin Burrows, or the Goblin Holdout in the Hollows",
        "Star Sentry" to "Anywhere in the mines. Hits count, not kills",
        "Treasure Hoarder" to "In the Upper Mines. Hits count, not kills",
        "Mines Slayer" to "Every mob of the mines counts",
        "Boss Corleone" to "Mithril Deposits, among Team Treasurite",
        "Team Treasurite" to "Grunts and Executives in the Mithril Deposits",
        "Yog" to "In the Magma Fields",
        "Automaton" to "In the Precursor Remnants",
        "Sludge" to "In the Jungle",
        "Thyst" to "They come out when you break amethyst",
        "Maniac" to "The mobs of a Glacite Mineshaft",
        "Mineshaft Explorer" to "Find and enter a Glacite Mineshaft",
        "Corpse Looter" to "Open the corpses in a Glacite Mineshaft",
        "Scrap" to "Ores of a Glacite Mineshaft, but not hard stone",
        "Amethyst Crystal" to "Through the traps of the Jungle Temple",
        "Jade Crystal" to "Four tools for the Mines of Divan",
        "Amber Crystal" to "First the King, then the Queen, in the Goblin Holdout",
        "Sapphire Crystal" to "Six robot parts for the Lost Precursor City",
        "Topaz Crystal" to "Defeat Bal in the Magma Fields",
        "Amber Gem" to "Orange glass, in the Goblin Holdout",
        "Sapphire Gem" to "Light blue glass, in the Precursor Remnants",
        "Jade Gem" to "Lime glass, in the Mithril Deposits",
        "Amethyst Gem" to "Purple glass, in the Jungle",
        "Topaz Gem" to "Yellow glass, in the Magma Fields",
        "Ruby Gem" to "Red glass, anywhere",
        "Onyx Gem" to "Black glass",
        "Aquamarine Gem" to "Blue glass",
        "Peridot Gem" to "Green glass",
        "Citrine Gem" to "Brown glass",
        "Glacite Collector" to "The ice in the tunnels",
        "Umber" to "Red sand and terracotta",
        "Tungsten" to "Cobblestone and clay",
        "Hard Stone" to "The plain stone, anywhere in the Hollows",
        "Chest Looter" to "Chests that appear while you mine",
    ).map { (words, tip) -> Regex(words) to tip }
}
