package dev.omega24.geode.test

import com.google.gson.JsonParser
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.configDir
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.LevelWay
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.ArmorStandRenderState
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.util.ARGB
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.math.abs

/** A pet past its highest level, in the grid, in the list, as the one that is out, and in its tooltip. */
class PetLevelMenuTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        writeItemData()
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            context.window(1920, 1080, 3)
            listOf("recipes off", "recipes on", "tooltips on").forEach(context::command)
            waitFor(context, { "no item data" }) { SkyItems.catalog != null }
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            for ((way, shown) in LevelWay.KIND.choices.zip(listOf("147", "100+47", "100 (147)", "100"))) {
                context.command("menu petLevel $way")
                context.command("menu pets list")
                fake.menu("(1/1) Pets", pets())
                val list = texts("list $shown")
                check(shown in list && "87" in list) { "$way: the list has $list" }
                fake.closeMenu()
                context.command("menu pets grid")
                fake.menu("(1/1) Pets", pets())
                val grid = texts("grid $shown")
                check(shown in grid && "[Lvl $shown] Bal" in grid) { "$way: the grid has $grid" }
                context.hover(BAL)
                val tip = texts("tooltip $shown")
                check(tip.count { "[Lvl $shown] Bal" in it } > 1) { "$way: the tooltip has $tip" }
                fake.closeMenu()
            }
            rarity(fake)
            skills(fake)
            button(fake)
            settings()
            apart(fake)
            hud(fake, world)
            listOf("menu petLevel", "menu pets").forEach { context.command("$it reset") }
        }
    }

    /** The ground of the inventory is behind each pet too, and goes with the same setting. */
    private fun rarity(fake: FakeSkyBlock) {
        val ground = ARGB.color(STRENGTH * 255 / 100, Rarity.LEGENDARY.color)
        context.command("slots strength $STRENGTH")
        for (look in listOf("grid", "list")) {
            for (isOn in listOf(true, false)) {
                context.command("menu pets $look")
                context.command("slots rarity ${if (isOn) "on" else "off"}")
                fake.menu("(1/1) Pets", pets())
                context.settle()
                val isThere = ground in Fits.measure(context).colors
                check(isThere == isOn) { "$look, rarity on is $isOn: the colour behind a pet is there: $isThere" }
                fake.closeMenu()
            }
        }
        listOf("slots rarity", "slots strength").forEach { context.command("$it reset") }
    }

    /** Each skill with a number, and with all that it has past its highest level or past the one that you may have. */
    private fun skills(fake: FakeSkyBlock) {
        val ways = mapOf(
            LevelWay.TRUE to listOf("Mining 71", "Taming 69", "Foraging 55"),
            LevelWay.REST to listOf("Mining 60+11", "Taming 50+19", "Foraging 54+1"),
            LevelWay.BOTH to listOf("Mining 60 (71)", "Taming 50 (69)", "Foraging 54 (55)"),
            LevelWay.WRITTEN to listOf("Mining 60", "Taming 50", "Foraging 54"),
        )
        for ((way, names) in ways) {
            context.command("menu petLevel $way")
            fake.menu("Your Skills", FullMenus.skillsPast())
            val all = texts("skills $way")
            val lost = (names + "Runecrafting 17" + "Carpentry 40") - all.toSet()
            check(lost.isEmpty()) { "$way: the skills have no $lost but $all" }
            context.hover(BAL)
            val tip = texts("skills $way tooltip")
            check(tip.count { it == names[0] } > 1) { "$way: the tooltip has $tip" }
            fake.closeMenu()
        }
        context.command("menu numbers off")
        fake.menu("Your Skills", FullMenus.skillsPast())
        texts("skills roman").let { check("Carpentry XL" in it) { "with Roman numerals the skills have $it" } }
        fake.closeMenu()
        context.command("menu numbers reset")
    }

    /** The mouse goes to the button once: each pick is at once in the menu, and the button stays where it is. */
    private fun button(fake: FakeSkyBlock) {
        context.command("menu petLevel ${LevelWay.TRUE}")
        for ((width, look) in listOf(480 to "grid", 480 to "list", 320 to "grid", 320 to "list")) {
            context.window(width * SCALE, if (width == 480) 792 else 720, SCALE)
            context.command("menu pets $look")
            fake.menu("(1/1) Pets", pets())
            context.settle()
            val start = Fits.find(context, NAMES[0])
            context.input.setCursorPos(start.first, start.second)
            for ((i, shown) in listOf("147", "100+47", "100 (147)", "100").withIndex()) {
                val all = texts("button $look $width ${i + 1}")
                check(shown in all && NAMES[i] in all) { "${NAMES[i]}: the $look has $all" }
                val at = Fits.find(context, NAMES[i])
                context.input.setCursorPos(at.first, at.second)
                check(abs(at.first - start.first) <= WIDEST * SCALE && at.second == start.second) {
                    "$look, $width: the button went from $start to $at"
                }
                pick(NAMES[(i + 1) % NAMES.size])
            }
            check("147" in texts("button $look $width again")) { "after the last way it is not the first one again" }
            fake.closeMenu()
        }
    }

    /** Opens the list with the mouse on the button, and takes [name] from it. */
    private fun pick(name: String) {
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        val (x, y) = Fits.find(context, name)
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    /** The settings page has the same words, and none is cut. */
    private fun settings() {
        for (width in listOf(640, 480, 320)) {
            context.window(width * SCALE, if (width == 320) 720 else width * SCALE * 11 / 20, SCALE)
            context.command("menu petLevel ${LevelWay.WRITTEN}")
            context.setScreen(::SettingsScreen)
            context.input.typeChars("pet level past the maximum")
            val all = texts("settings $width")
            check(NAMES.last() in all) { "$width: the settings have $all" }
            check(OWN !in all) { "$width: there are two settings for one thing: $all" }
            context.setScreen { null }
        }
    }

    /** Who had another way in tooltips keeps it, with a row for it. After a reset it follows the menus again. */
    private fun apart(fake: FakeSkyBlock) {
        context.window(480 * SCALE, 792, SCALE)
        listOf("menu pets grid", "menu petLevel ${LevelWay.TRUE}", "tooltips off").forEach(context::command)
        val file = configDir.resolve("settings.json")
        val old = JsonParser.parseString(file.readText()).asJsonObject
        old.addProperty("tooltips.petLevel", LevelWay.REST)
        old.addProperty("menu.petLevel", LevelWay.BOTH)
        file.writeText(old.toString())
        waitFor(context, { "the file is not read" }) {
            Modules.all().flatMap { it.settings }.any { it.key == "menu.petLevel" && it.shown == LevelWay.BOTH }
        }
        context.command("tooltips on")
        context.setScreen(::SettingsScreen)
        context.input.typeChars("pet level in tooltips")
        texts("settings apart").let { check(OWN in it && NAMES[1] in it) { "no row for the tooltips: $it" } }
        context.setScreen { null }
        fake.menu("(1/1) Pets", pets())
        context.hover(BAL)
        texts("apart").let { check("[Lvl 100+47] Bal" in it && "100 (147)" in it) { "not both ways: $it" } }
        context.command("tooltips petLevel reset")
        texts("joined").let { check("[Lvl 100+47] Bal" !in it) { "the tooltip does not follow: $it" } }
        fake.closeMenu()
    }

    /** The scoreboard, the line over the item grid and the line over your pet say it too, and not that of a stranger. */
    private fun hud(fake: FakeSkyBlock, world: TestSingleplayerContext) {
        context.window(1920, 1080, SCALE)
        fake.menu("(1/1) Pets", pets())
        texts("seen")
        fake.closeMenu()
        fake.sidebar(" §7⏣ §aYour Island", PURSE, BITS)
        fake.tab("§b§lInfo", "Area: §bPrivate Island", "", "§e§lPet:", " §7[Lvl 100] §6Bal", " §b§lMAX LEVEL", "")
        val name = listOf("[" to "dark_gray", "Lv100" to "gray", "] " to "dark_gray", "Bal" to "gold")
            .joinToString(",") { (text, color) -> "{text:\"$text\",color:\"$color\"}" }
        val tag = "{Marker:1b,NoGravity:1b,Invisible:1b,CustomNameVisible:1b,CustomName:{text:\"\",extra:[$name]}}"
        for (far in listOf(3, 6)) {
            world.server.runCommand("execute at @p rotated as @p run summon armor_stand ^ ^1 ^$far $tag")
        }
        context.command("gear on")
        for ((way, shown) in LevelWay.KIND.choices.zip(listOf("147", "100+47", "100 (147)", "100"))) {
            context.command("menu petLevel $way")
            for (gear in listOf("on", "off")) {
                context.command("gear pet $gear")
                fake.tab("§b§lInfo", "Area: §bPrivate Island", "", "§e§lPet:", " §7[Lvl 100] §6Bal", " §b§lMAX LEVEL")
                val said = if (gear == "on") "level $shown max" else "level $shown Bal max"
                check(Fits.says(context, said)) { "$way, gear $gear: ${Fits.all(context)}" }
                context.takeScreenshot("pet-level-hud-$gear $shown")
            }
            val wanted = listOf("[Lv$shown] Bal", "[Lv100] Bal")
            waitFor(context, { "$way: the lines over the pets are ${tags()}" }) { tags() == wanted }
        }
        follow(world)
        world.server.runCommand("kill @e[type=armor_stand]")
        listOf("gear pet reset", "gear off").forEach(context::command)
    }

    /** Your pet has its level behind a wall too, and the first one is not yours when it stays behind. */
    private fun follow(world: TestSingleplayerContext) {
        fun shows(
            why: String,
            isNew: (EntityRenderState) -> Boolean,
        ) = waitFor(context, { "$why: the lines over the pets are ${tags()}" }) {
            WorldTexts.names.any(isNew) && tags() == listOf("[Lv147] Bal", "[Lv100] Bal")
        }
        context.command("menu petLevel ${LevelWay.TRUE}")
        shows("in sight") { it is ArmorStandRenderState }
        WorldTexts.isCulled = true
        shows("behind a wall") { it !is ArmorStandRenderState }
        WorldTexts.isCulled = false
        world.server.runCommand(
            "execute at @p rotated as @p as @e[type=armor_stand,sort=nearest,limit=1] run tp @s ^ ^1 ^30",
        )
        shows("the first stays behind") { distance(it) > FAR }
    }

    private fun distance(state: EntityRenderState) =
        checkNotNull(Minecraft.getInstance().player).position().distanceTo(Vec3(state.x, state.y, state.z))

    /** What stands over each pet, the nearest first. */
    private fun tags() = WorldTexts.names.sortedBy(::distance).map { it.nameTag?.string }

    private fun texts(picture: String): List<String> {
        context.settle()
        val all = mutableListOf<String>()
        Texts.seen = { text, _ -> all += Fits.words(text) }
        context.settle()
        Texts.seen = null
        context.takeScreenshot("pets $picture")
        return all.map(String::trim)
    }

    private fun pets() = mapOf(
        BAL to pet("BAL", "§7[Lvl 100] §6Bal", 114_039_025.7, "§b§lMAX LEVEL", "§cClick to despawn!"),
        BAL + 1 to pet("BAL", "§7[Lvl 100] §6Bal", 25_400_000.0, "§b§lMAX LEVEL", "§eLeft-click to summon!"),
        BAL + 2 to
            pet("BAL", "§7[Lvl 87] §6Bal", 9_000_000.0, "§7Progress to Level 88: §e31.5%", "§eLeft-click to summon!"),
    )

    private fun pet(type: String, name: String, exp: Double, way: String, click: String) =
        item(Items.BONE, "PET", name, "§8Mining Pet", "", way, "", click, "", "§6§lLEGENDARY") {
            putString("petInfo", """{"type":"$type","exp":$exp,"tier":"LEGENDARY"}""")
        }

    private companion object {
        const val BAL = 10
        const val SCALE = 3
        const val STRENGTH = 40
        const val FAR = 20

        /** The names stand at the left of the button, so their middles are not the same. */
        const val WIDEST = 20
        const val OWN = "Pet level"
        val NAMES = listOf("true level", "100+extra", "100 (true)", "SkyBlock level")
    }
}
