package dev.omega24.geode.ui

import dev.omega24.geode.core.SettingTopic
import dev.omega24.geode.game.GeodeTextures
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

internal val SettingTopic.picture: ItemStack get() = pictures.getValue(icon)

/** Our own picture, or an item of the game until there is one. */
private val pictures by lazy {
    mapOf(
        "screen" to ("hud" to Items.ITEM_FRAME),
        "palette" to ("palette" to Items.BRUSH),
        "chest" to ("chest" to Items.CHEST),
        "sword" to ("items" to Items.IRON_SWORD),
        "tag" to ("tag" to Items.NAME_TAG),
        "book" to ("chat" to Items.WRITABLE_BOOK),
        "spyglass" to ("look" to Items.SPYGLASS),
        "pick" to ("mining" to Items.DIAMOND_PICKAXE),
        "rod" to ("fishing" to Items.FISHING_ROD),
        "axe" to ("forest" to Items.IRON_AXE),
        "blade" to ("combat" to Items.DIAMOND_SWORD),
        "bell" to ("alerts" to Items.BELL),
        "clock" to ("trackers" to Items.CLOCK),
        "compass" to ("waypoints" to Items.COMPASS),
        "keys" to ("keys" to Items.REPEATER),
        "geode" to ("system" to Items.AMETHYST_SHARD),
    ).mapValues { (_, both) -> GeodeTextures.icon("page_${both.first}", ItemStack(both.second)) }
}
