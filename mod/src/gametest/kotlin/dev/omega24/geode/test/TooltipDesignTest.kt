package dev.omega24.geode.test

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.TallTooltip
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry
import me.shedaniel.rei.api.common.plugins.PluginManager
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.Identifier
import net.minecraft.util.Util
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.DyedItemColor
import net.minecraft.world.item.component.ItemLore
import net.minecraft.world.item.component.TooltipDisplay
import java.awt.image.BufferedImage
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import javax.imageio.ImageIO
import kotlin.io.path.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.math.abs

class PickedToolsTest : PickedTooltips("Tools", "Fishing", "Hunting")

class PickedArmsTest : PickedTooltips("Dungeon", "Kuudra", "Slayer", "Weapons", "Armor", "Equipment")

class PickedUpgradesTest : PickedTooltips("Upgrades")

class PickedOthersTest : PickedTooltips("Accessories", "Pets", "Other", "Materials", "Buttons")

/**
 * A picture of only the card for each real item of these [kinds], without a key, with Alt and with Shift, and a line
 * for each with its size. With Alt every line of the game has to be there. With Hypixel's own pack in
 * `~/.cache/geode/hypixel-pack.zip` its signs and items show too; it is not ours, so it is never in the repo.
 */
abstract class PickedTooltips(private vararg val kinds: String) : FabricClientGameTest {
    @Volatile private var seen: TallTooltip.Seen? = null

    @Volatile private var lines = emptyList<String>()
    private val wrong = mutableListOf<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        val home = Path(System.getProperty("user.home"), ".cache/geode")
        writeItemData()
        home.resolve("neu.zip").takeIf { it.exists() }?.copyTo(dataDir.resolve("neu.zip"), overwrite = true)
        home.resolve("hypixel-pack.zip").takeIf { it.exists() }?.let { load(context, it) }
        context.runOnClient<RuntimeException> { listOf("recipes off", "recipes on").forEach(Commands::run) }
        TallTooltip.seen = { seen = it }
        // After ours, so these are the lines that everything else gets.
        ItemTooltipCallback.EVENT.register { _, _, _, all -> lines = all.map { it.string } }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            waitFor(context) { SkyItems.catalog != null }
            fake.sidebar(" §7⏣ §bVillage", "Purse: §61,204,551")
            context.input.resizeWindow(2576, 1440)
            context.runOnClient<RuntimeException> {
                it.options.guiScale().set(6)
                listOf("menu", "storage").forEach { id -> Modules.set(id, false) }
            }
            context.waitTicks(5)
            val items = context.computeOnClient<Map<String, RealItem>, RuntimeException> { realItems(hasLooks = true) }
            // Until its list is there REI says so in a box, which stands on the card.
            waitFor(context) { !PluginManager.areAnyReloading() && EntryRegistry.getInstance().size() > 1000 }
            context.waitTicks(20)
            // Each kind has its own page: the shine of a book beside a button would count as its tooltip.
            for (page in kinds.flatMap { kind -> items.entries.filter { it.value.kind == kind }.chunked(27) }) {
                skins(context, page.map { it.value.stack })
                fake.menu("Chest", page.withIndex().associate { (slot, entry) -> slot to entry.value.stack }, 3)
                context.waitTicks(5)
                page.forEachIndexed { slot, (key, item) -> pictures(context, fake, slot, key, item) }
                context.setScreen { null }
            }
            context.runOnClient<RuntimeException> { listOf("menu", "storage").forEach { Modules.set(it, true) } }
        }
        TallTooltip.seen = null
        check(wrong.isEmpty()) { wrong.joinToString("\n", "Tooltips:\n") }
    }

    private fun pictures(context: ClientGameTestContext, fake: FakeSkyBlock, slot: Int, key: String, item: RealItem) {
        context.hover(slot)
        val name = "${item.kind.lowercase()}--$key"
        context.runOnClient<RuntimeException> { Modules.set("tooltips", false) }
        context.waitTicks(2)
        val tall = seen!!.let { (it.bottom - it.top + 2 * EDGE) * 6 }
        plain(context, fake, slot, item, context.takeScreenshot("$name--before"))
        fake.answer(mapOf(slot to item.stack))
        context.waitTicks(2)
        context.runOnClient<RuntimeException> { Modules.set("tooltips", true) }

        fun take(view: String): TallTooltip.Seen {
            context.waitTicks(2)
            val at = seen!!
            val file = context.takeScreenshot("$name--$view")
            val size = if (at.sides == null) plain(context, fake, slot, item, file) else cut(file, at)
            println("PICK\t${item.kind}\t$key\t$view\t${file.name}\t$size\t$tall\t${at.most}")
            return at
        }
        take("normal")
        val short = lines
        if (item.kind == "Buttons") {
            if (seen!!.sides == null) wrong += "$key has the look of the game"
            val before = seen!!
            val texts = lines
            context.input.holdAlt()
            context.input.holdShift()
            context.waitTicks(3)
            val with = seen!!
            if (with.sides != before.sides || with.bottom - with.top != before.bottom - before.top || lines != texts) {
                wrong += "a key changes $key"
            }
            context.input.releaseShift()
            context.input.releaseAlt()
            context.waitTicks(1)
            if (before.most > 0) {
                context.input.scroll(-100.0)
                take("normal-2")
            }
            return
        }
        if (key.startsWith("dye")) {
            Thread.sleep(DYE_MILLIS)
            take("normal-2")
        }
        if (key in LISTED) {
            context.runOnClient<RuntimeException> { Commands.run("tooltips layout list") }
            take("normal-list")
            context.runOnClient<RuntimeException> { Commands.run("tooltips layout reset") }
        }
        if (key in LINED) {
            for (line in listOf("tapered", "bar")) {
                context.runOnClient<RuntimeException> { Commands.run("tooltips line $line") }
                take("normal-$line")
            }
            context.runOnClient<RuntimeException> { Commands.run("tooltips line reset") }
        }
        for ((view, options) in OPTIONS.filterKeys { it.startsWith("normal") }) {
            options(
                context,
                key,
                view,
                options,
                ::take,
            )
        }
        if (key in MOVING) moving(context, name)
        if (key == "drill") speed(context, "SLOW normal", 5.0)
        context.input.holdAlt()
        if (key == "drill") speed(context, "SLOW alt", 5.0)
        val most = take("alt").most
        val all = squeeze(lines.joinToString(""))
        val lore = item.stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()
        // That a part is missing says its empty box, in our words.
        for (line in (lore + item.stack.hoverName).filterNot { NO_PART.containsMatchIn(it.string.replace(CODE, "")) }) {
            if (squeeze(line.string) !in all) wrong += "$key lost with Alt: ${line.string}"
        }
        for ((view, options) in OPTIONS.filterKeys { it.startsWith("alt") }) {
            options(
                context,
                key,
                view,
                options,
                ::take,
            )
        }
        if (most > 0) {
            if (key == "gauntlet") scrolling(context, name)
            context.input.scroll(-100.0)
            take("alt-2")
        }
        context.input.releaseAlt()
        context.waitTicks(1)
        context.input.holdShift()
        context.waitTicks(2)
        if (lines != short) take("shift")
        if (key in BOTH) {
            context.input.holdAlt()
            context.waitTicks(3)
            // What Shift adds is at the end.
            context.input.scroll(-100.0)
            take("both")
            context.input.releaseAlt()
        }
        context.input.releaseShift()
        context.waitTicks(1)
    }

    /** What a few of the options do, each on two items. */
    private fun options(
        context: ClientGameTestContext,
        key: String,
        view: String,
        on: Options,
        take: (String) -> Unit,
    ) {
        if (key !in on.items) return

        fun set(value: (String) -> String) = context.runOnClient<RuntimeException> {
            for ((option, own) in on.set) Commands.run("tooltips $option ${value(own)}")
        }
        set { it }
        take(view)
        set { "reset" }
    }

    /** Once through all that moves, a picture for each step. */
    private fun moving(context: ClientGameTestContext, name: String) {
        for (step in 0 until STEPS) {
            TallTooltip.millis = { step * STEP_MILLIS }
            context.waitTicks(1)
            cut(context.takeScreenshot("$name--moving-%02d".format(step)), seen!!)
        }
        TallTooltip.millis = Util::getMillis
    }

    /** A picture for each step of the wheel, down to the end. */
    private fun scrolling(context: ClientGameTestContext, name: String) {
        for (step in 0 until STEPS) {
            cut(context.takeScreenshot("$name--scrolling-%02d".format(step)), seen!!)
            if (seen!!.offset == seen!!.most) break
            context.input.scroll(-1.0)
            context.waitTicks(2)
        }
    }

    /** Leaves only the card, with nothing in the steps of its corners. */
    private fun cut(file: Path, at: TallTooltip.Seen): String {
        val sides = at.sides!!
        val all = ImageIO.read(file.toFile())
        val edge =
            (at.top + 3 * CORNER * DOTS until at.bottom - 3 * CORNER * DOTS).map { all.getRGB(sides.last - 1, it) }
        // The colours of an edge that shines flow into each other; what lies on it does not.
        val isCut =
            edge.zipWithNext().any { (a, b) ->
                (0..16 step 8).any { abs((a shr it and 0xFF) - (b shr it and 0xFF)) > 60 }
            }
        if (isCut) {
            wrong += "something lies on ${file.name}"
            ImageIO.write(all, "png", file.resolveSibling("whole-${file.name}").toFile())
        }
        val out = BufferedImage(sides.last - sides.first, at.bottom - at.top, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until out.height) {
            for (x in 0 until out.width) {
                val (right, low) = out.width - 1 - x to out.height - 1 - y
                val isOut = minOf(x, right) / DOTS + minOf(y, low) / DOTS < CORNER
                if (!isOut) out.setRGB(x, y, all.getRGB(sides.first + x, at.top + y) or (0xFF shl 24))
            }
        }
        ImageIO.write(out, "png", file.toFile())
        return "${out.width}\t${out.height}"
    }

    /** What the game draws does not say where it is: it is all that is gone when the item has no tooltip. */
    private fun plain(
        context: ClientGameTestContext,
        fake: FakeSkyBlock,
        slot: Int,
        item: RealItem,
        file: Path,
    ): String {
        val with = ImageIO.read(file.toFile())
        fake
            .answer(
                mapOf(
                    slot to
                        item.stack.copy().apply {
                            set(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay(true, sortedSetOf()))
                        },
                ),
            )
        context.waitTicks(3)
        val other = context.takeScreenshot("without")
        val without = ImageIO.read(other.toFile())

        // The sky behind the menu gets a little darker between the two.
        fun isGone(x: Int, y: Int): Boolean {
            val (a, b) = with.getRGB(x, y) to without.getRGB(x, y)
            return (0..16 step 8).any { abs((a shr it and 0xFF) - (b shr it and 0xFF)) > 12 }
        }
        val columns = (0 until with.width).filter { x -> (0 until with.height).any { isGone(x, it) } }
        val rows = (0 until with.height).filter { y -> columns.any { isGone(it, y) } }
        val out =
            with
                .getSubimage(
                    columns.first(),
                    rows.first(),
                    columns.last() - columns.first() + 1,
                    rows.last() - rows.first() + 1,
                )
        ImageIO.write(out, "png", file.toFile())
        other.deleteExisting()
        return "${out.width}\t${out.height}"
    }

    private fun squeeze(text: String) = text.replace(CODE, "").filterNot { it.isWhitespace() || it in OURS }

    private companion object {
        val CODE = Regex("§.")
        val NO_PART = Regex(" NONE$|: Not Installed$")

        /** Letters that are only room, for our signs. */
        val OURS = '\uF700'..'\uF7FF'
        val LISTED = setOf("drill", "unstable-helmet", "hyperion", "gauntlet")
        val BOTH = setOf("drill", "axe", "gauntlet")
        val LINED = setOf("unstable-helmet", "spirit-leap")

        val OPTIONS = mapOf(
            "normal-names" to Options(listOf("divan", "rod"), mapOf("layout" to "list")),
            "alt-order" to
                Options(
                    listOf("axe", "drill-gemstone"),
                    mapOf("altOrder" to "abilities,parts,stats,gems,enchants,bonuses,text"),
                ),
            "normal-full" to Options(listOf("divan", "axe"), mapOf("enchantTexts" to "on")),
            "normal-least" to
                Options(
                    listOf("hyperion", "drill"),
                    listOf(
                        "gems",
                        "enchants",
                        "text",
                        "parts",
                        "counters",
                        "abilities",
                        "bonuses",
                        "needs",
                        "clicks",
                        "foot",
                    ).associateWith { "never" } + mapOf("line" to "off"),
                ),
        )

        /** One of each rarity that shines, and a dye. */
        val MOVING = setOf("dye", "drill", "divan", "starstone", "god-potion", "annihilator", "skin-terror")

        /** Together they are as long as all colours and lights take to come back. */
        const val STEPS = 64
        const val STEP_MILLIS = 62L

        /** The colours of a dye come back after four seconds. */
        const val DYE_MILLIS = 1500L

        /** Around the text of a tooltip of the game, in its pixels. */
        const val EDGE = 4

        /** Screen pixels for one of the card, and how many of them its corners take. */
        const val DOTS = 4
        const val CORNER = 3
    }
}

/** Until its skin is there, and when it can not be had, a head has the face of a player. */
internal fun skins(context: ClientGameTestContext, stacks: List<ItemStack>) {
    val all = context.computeOnClient<List<CompletableFuture<Boolean>>, RuntimeException> { game ->
        stacks.mapNotNull { it.get(DataComponents.PROFILE) }.map { profile ->
            game.playerSkinRenderCache().lookup(profile).thenApply { it.isPresent }
        }
    }
    waitFor(context) { all.all { it.isDone } }
    check(all.all { it.join() }) { "a skin did not load" }
}

/** The pack that Hypixel sends. */
internal fun load(context: ClientGameTestContext, pack: Path) {
    context.runOnClient<RuntimeException> { game ->
        // A test before this one in the same game has it already.
        if ("file/${pack.name}" in game.resourcePackRepository.selectedIds) return@runOnClient
        pack.copyTo(game.resourcePackDirectory.createDirectories().resolve(pack.name), overwrite = true)
        game.resourcePackRepository.reload()
        check(game.resourcePackRepository.addPack("file/${pack.name}")) { "the game does not take the pack" }
        game.options.updateResourcePacks(game.resourcePackRepository)
    }
    waitFor(context) { Minecraft.getInstance().gui.overlay() == null }
}

/** What to [set] to see it on these [items]. */
private class Options(val items: List<String>, val set: Map<String, String>)

internal class RealItem(val kind: String, val stack: ItemStack)

/** What a player had, without who it was and when. With [hasLooks] each has the picture that the item data knows. */
internal fun realItems(hasLooks: Boolean = false): Map<String, RealItem> =
    JsonParser
        .parseString(PickedTooltips::class.java.getResource("/tooltips.json")!!.readText())
        .asJsonObject
        .entrySet()
        .associate { (key, json) ->
            val item = json.asJsonObject
            val data = CompoundTag.CODEC.parse(JsonOps.INSTANCE, item["data"]).getOrThrow()
            val stack = FakeSkyBlock
                .item(
                    BuiltInRegistries.ITEM.getValue(Identifier.parse(item["item"].asString)),
                    data.getStringOr("id", ""),
                    item["name"].asString,
                    *item["lore"].asJsonArray.map { it.asString }.toTypedArray(),
                ) { merge(data) }
                .apply {
                    // Hypixel hides what the game says about a sword, a potion or leather.
                    val games = listOf(
                        DataComponents.ATTRIBUTE_MODIFIERS,
                        DataComponents.DYED_COLOR,
                        DataComponents.POTION_CONTENTS,
                    )
                    set(
                        DataComponents.TOOLTIP_DISPLAY,
                        games.fold(TooltipDisplay.DEFAULT) { all, part -> all.withHidden(part, true) },
                    )
                }
            key to RealItem(item["kind"].asString, if (hasLooks) look(stack, item) else stack)
        }

private fun <T : Any> ItemStack.put(part: DataComponentType<T>, from: ItemStack) = from.get(part)?.let { set(part, it) }

/**
 * How it looked: a head has the texture that Hypixel sent, which is that of its skin and of what was chosen for it, and
 * leather has the colour of its dye. Which model Hypixel's pack uses for the others is in the public data.
 */
private fun look(stack: ItemStack, item: JsonObject): ItemStack {
    val texture = item["texture"]?.asString
    val id = SkyItems.id(stack).takeIf { SkyItems.catalog!!.items.containsKey(it) }
    val look = texture?.let(SkyItems::head) ?: id?.let { SkyItems.stack(it).copy() } ?: return stack
    return look.apply {
        for (part in listOf(DataComponents.CUSTOM_NAME, DataComponents.CUSTOM_DATA, DataComponents.TOOLTIP_DISPLAY)) {
            put(part, stack)
        }
        set(DataComponents.LORE, stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY))
        item["color"]?.let { set(DataComponents.DYED_COLOR, DyedItemColor(it.asInt)) }
    }
}
