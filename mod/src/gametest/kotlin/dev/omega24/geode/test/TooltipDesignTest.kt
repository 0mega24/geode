package dev.omega24.geode.test

import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.TallTooltip
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.TooltipDisplay

class TableTooltipTest : TooltipDesigns("table")

class IconsTooltipTest : TooltipDesigns("icons")

class LargeTooltipTest : TooltipDesigns("large")

/**
 * A picture of each kind of item in one [design], and how high it is. The items are real ones, from recordings. Each
 * design is a test, so they can run beside each other.
 */
abstract class TooltipDesigns(private val design: String) : FabricClientGameTest {
    @Volatile private var seen: TallTooltip.Seen? = null

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        writeItemData()
        context.runOnClient<RuntimeException> { listOf("recipes off", "recipes on").forEach(Commands::run) }
        TallTooltip.seen = { seen = it }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            waitFor(context) { SkyItems.catalog != null }
            fake.sidebar(" §7⏣ §bVillage", "Purse: §61,204,551")
            val items = context.computeOnClient<Map<String, ItemStack>, RuntimeException> { realItems() }
            val slots = items.keys.withIndex().associate { (i, key) -> key to i }
            context.runOnClient<RuntimeException> { listOf("menu", "storage").forEach { Modules.set(it, false) } }
            context.waitTicks(5)

            fun open(scale: Int, width: Int, height: Int) {
                context.input.resizeWindow(width, height)
                context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
                context.waitTicks(3)
                fake.menu("Chest", slots.entries.associate { (key, slot) -> slot to items.getValue(key) }, 3)
                context.waitTicks(3)
            }

            fun look(name: String, key: String) {
                context.hover(slots.getValue(key))
                context.waitTicks(2)
                context.takeScreenshot(name)
                val at = seen!!
                println("TIP $name ${at.sides?.first} ${at.top} ${at.sides?.last} ${at.bottom} ${at.most}")
            }
            open(6, 2576, 1440)
            if (design == "table") {
                context.runOnClient<RuntimeException> { Modules.set("tooltips", false) }
                for (key in items.keys) look("game-$key", key)
                context.runOnClient<RuntimeException> { Modules.set("tooltips", true) }
                // Beside all slots: what Geode needs without a tooltip.
                context.input.setCursorPos(5.0, 5.0)
                speed(context, "TIP none", 5.0)
            }
            context.runOnClient<RuntimeException> { Commands.run("tooltips design $design") }
            for (key in items.keys) look("$design-$key", key)
            context.hover(slots.getValue("drill"))
            speed(context, "TIP $design drill", 5.0)
            context.input.holdAlt()
            look("$design-drill-alt", "drill")
            context.input.scroll(-4.0)
            context.waitTicks(2)
            look("$design-drill-alt-scrolled", "drill")
            context.input.releaseAlt()
            context.waitTicks(3)
            context.input.holdShift()
            for (key in listOf("drill", "pet", "gauntlet")) look("$design-$key-shift", key)
            context.input.releaseShift()
            open(3, 1920, 1056)
            look("$design-drill-scale3", "drill")
            context.runOnClient<RuntimeException> {
                Commands.run("tooltips design reset")
                listOf("menu", "storage").forEach { Modules.set(it, true) }
            }
            context.setScreen { null }
        }
        TallTooltip.seen = null
    }
}

/** What a player had, without who it was and when. */
internal fun realItems(): Map<String, ItemStack> =
    JsonParser
        .parseString(TooltipDesigns::class.java.getResource("/tooltips.json")!!.readText())
        .asJsonObject
        .entrySet()
        .associate { (key, json) ->
            val item = json.asJsonObject
            val data = CompoundTag.CODEC.parse(JsonOps.INSTANCE, item["data"]).getOrThrow()
            key to FakeSkyBlock
                .item(
                    BuiltInRegistries.ITEM.getValue(Identifier.parse(item["item"].asString)),
                    data.getStringOr("id", ""),
                    item["name"].asString,
                    *item["lore"].asJsonArray.map { it.asString }.toTypedArray(),
                ) { merge(data) }
                .apply {
                    // Hypixel hides what the game says about a sword or a pickaxe.
                    set(
                        DataComponents.TOOLTIP_DISPLAY,
                        TooltipDisplay.DEFAULT.withHidden(DataComponents.ATTRIBUTE_MODIFIERS, true),
                    )
                }
        }
