package dev.omega24.geode

import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.module.chat.Compact
import dev.omega24.geode.module.chat.Levels
import dev.omega24.geode.module.chat.Loot
import dev.omega24.geode.module.chat.Show
import dev.omega24.geode.module.chat.Topic
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import org.junit.jupiter.api.TestFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** All lines are from recorded chat. */
class CompactTest {
    init {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    @BeforeTest
    fun `levels are numbers`() {
        RomanLevels.isNumber = true
    }

    @AfterTest
    fun `levels as they came`() {
        RomanLevels.isNumber = false
    }

    private fun read(vararg lines: String) = Compact().let { c -> lines.map { said(c.read(it)) } }

    /** What you see; [AGAIN] stands before a line that takes the place of the one before. */
    private fun said(result: Compact.Result?) = when (result) {
        null -> null
        is Compact.Hide, is Compact.Hold, is Compact.More -> HIDE
        is Compact.End -> result.line?.let { if (result.isToast) TOAST + it.card else it.text }
        is Compact.Toast -> TOAST + result.text
        is Compact.Short -> result.text
        is Compact.Own -> result.line.text
        is Compact.Sum -> (if (result.isAgain) AGAIN else "") + result.line.text
    }

    @TestFactory
    fun `lines that say little get short`() = table(
        Case(
            "the stash",
            listOf(
                "§f                 §7You have §31,361 §7materials stashed away!",
                "§f               §8(This totals 2 types of materials stashed!)",
                "§f                §3§l>>> §3§lCLICK HERE§b to pick them up! §3§l<<<",
            ),
            listOf("§e§lStash§8: §fmaterials §7x1,361 §8- §bpick up", HIDE, HIDE),
        ),
        Case(
            "the buff of the day",
            listOf("§bNew day! §eYour §2Lottery §ebuff changed!", "§eNew buff§r: §fGain §6+50 Mangrove Fortune§f."),
            listOf(HIDE, "§2§lLottery§8: §fGain +50 Mangrove Fortune"),
        ),
        Case(
            "a fire sale",
            listOf(
                "§6§k§lA§r §c§lFIRE SALE §r§6§k§lA\n§c♨ §eSelling multiple items for a limited time!\n" +
                    "§c   ♨ §6Tactical Canine Wolf Skin §e(§a1,320 left§e)§c\n" +
                    "§c   ♨ §4Tactical Wolfhound Helmet Skin §e(§a4,654 left§e)§c\n" +
                    "§c♨ §a§l[WARP] §eTo §dElizabeth §ein the next §c2d 10h 29m §eto grab yours!",
            ),
            listOf(
                "§c§lFire sale§8: §4Tactical Wolfhound Helmet Skin§8, §6Tactical Canine Wolf Skin " +
                    "§8- §7§o2d 10h 29m §8- §bwarp",
            ),
        ),
        Case(
            "a phone that rings",
            listOf("§e✆ RING... ", "§e✆ RING... RING... ", "§e✆ RING... RING... RING... "),
            List(3) { "§e✆ Ringing" },
        ),
        Case("an ad", listOf(AD), listOf(HIDE)),
        Case("sacks", listOf(SACKS), listOf(SACKS)),
        Case(
            "people",
            listOf("§8[§b201§8] §b[MVP§c+§b] Stranger§f: You have 5 materials stashed away!"),
            listOf(null),
        ),
        Case("a drop", listOf("§6§lRARE DROP! §9Goblin Omelette §b(+212% ✯ Magic Find)"), listOf(null)),
        Case(
            "a commission",
            listOf(
                "§a§lTREASURE HOARDER PUNCHER §eCommission Complete! Visit the King to claim your rewards!",
                "§a§l2X MITHRIL POWDER COLLECTOR §eCommission Complete! Visit the King to claim your rewards!",
                "§8[§b201§8] §b[MVP§c+§b] Stranger§f: MITHRIL MINER Commission Complete!",
            ),
            listOf(
                "$AGAIN§9§lCommission done§8: §fTreasure Hoarder Puncher §8- §bclaim",
                "$AGAIN§9§lCommission done§8: §f2x Mithril Powder Collector §8- §bclaim",
                null,
            ),
        ),
    ) { lines -> read(*lines.toTypedArray()) }

    @TestFactory
    fun `lines of a dungeon and the party get small`() = table(
        Case(
            "an ability",
            "§6Ragnarok §ais ready to use! Press §6§lDROP§a to activate it!",
            "§6Ragnarok §ais ready to use! Press §6DROP§a to activate it!",
        ),
        Case("the end", "§cWarning! The instance will close in 10s.", "§cWarning! The instance will close in 10s."),
        Case("the party", "§eYou left the party.", "§eYou left the party."),
        Case("of a person", "§b[MVP§c+§b] Stranger§f: You left the party.", null),
    ) { line -> read(line).single() }

    /** From the patterns and examples of SkyHanni (LGPL-2.1) and Skyblocker (LGPL-3.0). */
    @TestFactory
    fun `lines of potions, fights, farming and factory get short`() = table(
        Case(
            "a potion",
            "§a§lBUFF! §fYou were splashed by §b[MVP§c+§b] Stranger §fwith §r§cStrength VIII§r§f! " +
                "Press TAB or type /effects to view your active effects!",
            "§2§lEffect§8: §cStrength VIII §8- §7§oby Stranger",
        ),
        Case("a candy", "§a§lBUFF! §fYou have gained §r§2Poisoned Candy I§r§f!", "§2§lEffect§8: §2Poisoned Candy I"),
        Case(
            "an ability",
            "§7Your Implosion hit §r§c3 §r§7enemies for §r§c1,234,567.8 §r§7damage.",
            "§7Implosion x3 §8- §c1,234,567.8",
        ),
        Case("healing", "§aYou healed yourself for 1,234 health!", "§aYou healed yourself for 1,234 health!"),
        Case(
            "Anita",
            "§e[NPC] Jacob§f: §rYour §9Anita's Talisman §fis giving you §6+25☘ Carrot Fortune §fduring the contest!",
            "§2§lAnita's Talisman§8: §6+25 Carrot Fortune",
        ),
        Case(
            "an event level",
            "§f     §r§7You are now §r§aEvent Level §r§e5§r§7!",
            "§7You are now Event Level 5!",
        ),
        Case("its head", "§f     §r§6§k#§r§6 LEVEL UP! §r§6§k#", HIDE),
        Case("another head", "§3§lSKYBLOCK LEVEL UP!", null),
        Case("a legacy item", "§cYou currently have one or more Legacy Items in your inventory or sacks!", HIDE),
        Case("what one shows", "§b[MVP§c+§b] Stranger §fis holding §8[§6Heroic Hyperion§8]", null),
        Case("a guild", "§b[MVP§c+§b] Stranger §ewas promoted from Member to Officer", null),
    ) { line -> read(line).single() }

    /** `☠ You` is always yours. */
    @TestFactory
    fun `a death far away is gone when you want it`() = table(
        Case("near", "§c ☠ §r§7§bFriend§r§7 was killed by Zealot§r§7.", false),
        Case("far", "§c ☠ §r§7§bStranger§r§7 was killed by Zealot§r§7.", true),
        Case("yours", "§c ☠ §r§7You were killed by Zealot§r§7.", false),
    ) { line -> Compact(isNear = { it == "Friend" }).read(line) == Compact.Hide }

    @Test
    fun `each topic can be whole or gone`() {
        assertEquals(null, said(Compact { Show.FULL }.read(AD)))
        assertEquals(HIDE, said(Compact { if (it == Topic.SACKS) Show.HIDDEN else it.default }.read(SACKS)))
    }

    @TestFactory
    fun `announcements are gone and rewards to claim are one line`() = table(
        Case("Watchdog", WATCHDOG, List(4) { HIDE }),
        Case("a player who says the same", listOf("§7Stranger§7: [WATCHDOG ANNOUNCEMENT]"), listOf(null)),
        Case(
            "deliveries, and a click of their own",
            listOf("§6You have §e16 §6unclaimed deliveries!", "§f      §6§l>>> §6§lCLICK HERE§e to claim! §6§l<<<"),
            listOf("§e§lJerry§8: §fdeliveries §7x16 §8- §bclaim", HIDE),
        ),
        Case(
            "another reward",
            listOf("§aYou have §b4 §aunclaimed leveling rewards!", "§eClick here to view them!"),
            listOf("§e§lUnclaimed leveling rewards§8: §f4 §8- §bclaim", HIDE),
        ),
        Case(
            "traps",
            listOf(
                "§6HUNT §e- §a5 §eof your §6Hunting Traps §ecaught something!",
                "§7[§eClick here to collect them.§7]",
            ),
            listOf("§e§lHunting Traps§8: §f5 §8- §bcollect", HIDE),
        ),
    ) { lines -> read(*lines.toTypedArray()) }

    @TestFactory
    fun `an event reward shows as you want it`() = table(
        Case("whole", Show.FULL, EVENT_REWARD),
        Case("gone", Show.HIDDEN, emptyList()),
        Case("a toast", Show.TOAST, listOf("$TOAST§eUnclaimed event reward§8: §f1")),
        Case("small", Show.AUTO, listOf(REWARD)),
    ) { show -> chat(Compact { if (it == Topic.CLAIMS) show else it.default }, EVENT_REWARD) }

    private val divider = "§e§l" + "▬".repeat(64)
    private val doubled = "§a§lSERENDIPITOUS! §2Your Crystal Serendipity attribute doubled your rewards!"

    private fun chest(vararg things: String) =
        listOf(divider, "  §6§lCHEST LOCKPICKED ", "  §a§lREWARDS", *things, divider)

    private val first = chest(
        "    §f\uE008 Rough Amethyst Gemstone §8x16",
        "    §a\uE008 Flawed Amethyst Gemstone",
        "    §aSludge Juice §8x25",
        "    §dGemstone Powder §8x1,056",
    )
    private val second = chest("    §f\uE008 Rough Amethyst Gemstone §8x48", "    §aSludge Juice §8x5")

    private val small = "§6§lChest§8: §aSludge Juice §7x5§8, §fRough Amethyst §7x48"

    @Test
    fun `a chest is one line with its rare things first`() {
        val lines = read("§aYou uncovered a treasure chest!", *first.toTypedArray(), *second.toTypedArray())
        assertEquals(
            listOf(
                "§6§lChest§8: §aSludge Juice §7x25§8, §aFlawed Amethyst§8, §fGem Powder §7x1,056§8, §fRough Amethyst §7x16",
                "§6§lChest§8: §aSludge Juice §7x5§8, §fRough Amethyst §7x48",
            ),
            lines.filter { it != HIDE },
        )
        // The doubled rewards may be told before or after the divider.
        val inside = read(*second.dropLast(1).toTypedArray(), doubled, divider).last { it != HIDE }
        assertEquals("$small §8- §2doubled", inside)
        val after = read(*second.toTypedArray(), doubled).last()
        assertEquals("$AGAIN$small §8- §2doubled", after)
    }

    @Test
    fun `chests add up while you dig when you want it`() {
        val lines = Compact({ true }).let { (first + second).map { line -> said(it.read(line)) } }.filter { it != HIDE }
        val sum = "§6§lChests §7x2§8: §aSludge Juice §7x30§8, §aFlawed Amethyst§8, " +
            "§fGem Powder §7x1,056§8, §fRough Amethyst §7x64"
        assertEquals(AGAIN + sum, lines.last())
        assertEquals(2, lines.size)
    }

    @Test
    fun `the old lines of a chest and rewards of other things stay`() {
        val old = Compact { if (it == Topic.CHESTS) Show.FULL else it.default }
        assertEquals(first.drop(1).dropLast(1).map { null }, first.drop(1).dropLast(1).map(old::read))
        val gift = arrayOf("    §7§fWhite Gift §8x3", "    §7§8+§610,000 Coins", "§a§l                 REWARDS")
        assertEquals(listOf(null, null, null), read(*gift))
        assertEquals(listOf(null, null, null), read(*first.toTypedArray(), *gift).takeLast(3))
    }

    /** From the tests of CrystalNucleusApi and CrystalNucleusChatFilter in SkyHanni (LGPL-2.1). */
    @TestFactory
    fun `a crystal and the bundle of the Nucleus are one line`() = table(
        Case(
            "the bundle of the Nucleus",
            listOf(
                divider,
                "  §r§5§lCRYSTAL NUCLEUS LOOT BUNDLE",
                "  §r§a§lREWARDS",
                "    §r§5Jungle Key",
                "    §r§dGemstone Powder §8x4,000",
                divider,
            ),
            List(5) { HIDE } + "§5§lNucleus bundle§8: §5Jungle Key§8, §fGem Powder §7x4,000",
        ),
        Case(
            "a crystal",
            listOf(
                "§5§l" + "▬".repeat(64),
                "§f                       §r§5§l✦ CRYSTAL FOUND §r§7(1§r§7/5§r§7)",
                "§f                              §r§5Amethyst Crystal",
                "§5§l" + "▬".repeat(64),
                "  §r§dKeep exploring the §r§5Crystal Hollows §r§dto find the rest!",
            ),
            listOf(HIDE, HIDE, "§5§lCrystal found§8: §5Amethyst Crystal §8- §7§o1 of 5", HIDE, HIDE),
        ),
    ) { lines -> read(*lines.toTypedArray()) }

    /** Whole blocks as Hypixel sends them, with their empty lines; the numbers are made up. */
    @TestFactory
    fun `one chest is one, and other rewards stay`() = table(
        Case(
            "a chest with its empty line",
            listOf(
                divider,
                "  §6§lCHEST LOCKPICKED ",
                "",
                "  §a§lREWARDS",
                "    §f\ue003 Rough Topaz Gemstone §8x12",
                divider,
            ),
            List(5) { HIDE } + "§6§lChest§8: §fRough Topaz §7x12",
        ),
    ) { lines -> Compact({ true }).let { lines.map { line -> said(it.read(line)) } } }

    private val line = "§3§l" + "▬".repeat(64)
    private val xp = "    §8+§b1 SkyBlock XP"

    /** With the order, the steps to the right and the lines of a block as they were recorded. */
    private val sunflower = listOf(
        "  §b§lGARDEN MILESTONE §3Sunflower §8XX➜§3XXI",
        "  §6Milestone XXII in §a400k Sunflowers",
        "   §b§lCO-OP » §7Unlocked while you were offline",
        "  §a§lREWARDS",
        "    §8+§2210 §7Garden Experience",
        "    §8+§350,000 §7Farming Experience",
        xp,
    )

    /**
     * The gain of each skill that has one, as it was recorded or as in Hypixel's own list of skills
     * (api.hypixel.net/v2/resources/skyblock/skills).
     */
    @TestFactory
    fun `a gain that is written as a sentence stands in the line`() = table(
        Case(
            "farming, on two lines",
            listOf(
                "     §7§fGrants §a+§8132➜§a136§f §6\ue051 Farming Fortune§f, which increases your",
                "     §fchance for multiple crops.",
            ),
            "§6+4 Farming Fortune",
        ),
        Case(
            "fishing has two",
            listOf(
                "     §7§fGrants §a+§822➜§a23§f §b\ue00c Fishing Speed§f.",
                "   §eTrawler XXIII",
                "     §7§fDeal §888➜§a92%§f more damage to §3Sea Creatures§f.",
            ),
            "§b+1 Fishing Speed§8, §3+4% damage to Sea Creatures",
        ),
        Case(
            "mining, the first level",
            listOf("     Grants +4 \ue053 Mining Fortune, which increases your chance for multiple ore drops."),
            "§f+4 Mining Fortune",
        ),
        Case(
            "foraging",
            listOf("     Grants +224➜228 \ue054 Foraging Fortune, which increases your chance for multiple logs."),
            "§f+4 Foraging Fortune",
        ),
        Case("combat", listOf("     Deal 209➜210% more damage to mobs."), "§f+1% damage to mobs"),
        Case("combat, the first level", listOf("     Deal 4% more damage to mobs."), "§f+4% damage to mobs"),
        Case(
            "enchanting",
            listOf("     Earn 295➜+300% XP Orbs from all sources."),
            "§f+5% XP Orbs from all sources",
        ),
        Case(
            "alchemy",
            listOf("     Potions that you brew have a 49➜50% longer duration."),
            "§f+1% longer duration",
        ),
        Case("hunting", listOf("     Grants +1.96➜2 ❣ Charm Chance."), "§f+0.04 ❣ Charm Chance"),
        Case("taming", listOf("   +Gain 11.8➜12% Exp Share rate."), "§f+0.2% Exp Share rate"),
        Case("taming, the first level", listOf("   +Gain 0.2% Exp Share rate."), "§f+0.2% Exp Share rate"),
        Case("a place is no gain", listOf("   Access to Level 4 Runes"), "§fAccess to Level 4 Runes"),
    ) { lines ->
        val head = listOf("  §b§lSKILL LEVEL UP §3Any §8XXXIII➜§3XXXIV", "  §a§lREWARDS", "   §ePerk XXXIV")
        blocks(Compact(), head + lines + line).single().substringAfter("\n")
    }

    /** What no rule knows is not guessed: it only shows when you point at the line, with all of the block. */
    @Test
    fun `a sentence without a known gain is not in the line`() {
        val head = listOf("  §b§lSKILL LEVEL UP §3Any §8II➜§3III", "  §a§lREWARDS", "   §ePerk III")
        val lines = listOf("     §fMobs that you hit 5 times burn.", "   §8+§c5§c Health", line)
        assertEquals(listOf("§b§lSKILL LEVEL UP §3Any §82 > §33\n§c+5 Health"), blocks(Compact(), head + lines))
    }

    private val worm = listOf(
        "§f                                  §6§lBESTIARY",
        "§f                         §b§lFlaming Worm §7§8XIV §8➡§b §bXV",
        "",
        "§f                                  §6§lREWARDS",
        "§f                      §8+§a3 Flaming Worm §b\ue01a Magic Find",
        "§f                       §8+§a3 Flaming Worm §c\ue00d Strength",
        "§f                          §8+§62% §aFlaming Worm §7coins",
        "§f                    §a+50% §7chance for extra §aXP Orbs",
        "§f                               §8+§b1 SkyBlock XP",
    )
    private val sunflowers =
        "§bSunflower milestone 20 > 21§8: §2+210 Garden XP§8, §3+50,000 Farming XP§8, §b+1 SkyBlock XP"
    private val worms = "§bFlaming Worm bestiary 14 > 15§8: §b+3 Magic Find§8, §c+3 Strength§8, §6+2% coins§8, " +
        "§a+50% XP Orbs§8, §b+1 SkyBlock XP"

    @TestFactory
    fun `a level up says what it gave`() = table(
        Case(
            "a skill, with a perk and what it does",
            listOf(
                line,
                "  §b§lSKILL LEVEL UP §3Combat §8XXXIII➜§3XXXIV",
                "",
                "  §a§lREWARDS",
                "   §eWarrior XXXIV",
                "     §7§fDeal §8132➜§a136%§f more damage to mobs.",
                "   §7§8+§90.5%§9\ue02c Crit Chance",
                "   §7§8+§6450,000 Coins",
                "   §7§8+§b20 SkyBlock XP",
                line,
            ),
            listOf(
                "§b§lSKILL LEVEL UP §3Combat §833 > §334\n" +
                    "§a+4% damage to mobs§8, §9+0.5% Crit Chance§8, §6+450,000 Coins§8, §b+20 SkyBlock XP",
            ),
        ),
        Case("a crop, while you were away", listOf(line) + sunflower + line, listOf(sunflowers)),
        Case("a mob, with its text in the middle", listOf(line) + worm + line, listOf(worms)),
        Case(
            "two at once",
            listOf(line) + sunflower + line + line + worm + line,
            listOf(sunflowers, worms),
        ),
        Case("two without a divider", sunflower + worm, listOf(sunflowers, worms)),
        Case(
            "a line of somebody in the middle",
            sunflower.take(4) + "§aA crop grew." + sunflower.drop(4) + line,
            listOf("§aA crop grew.", sunflowers),
        ),
        Case(
            "a form that nobody knows",
            listOf("  §b§lISLAND UNLOCKED", "  §7You can go there now.", line),
            listOf("  §b§lISLAND UNLOCKED", "  §7You can go there now.", line),
        ),
        Case(
            "a chest right behind it",
            sunflower + "  §6§lSHOP OPENED",
            listOf("  §6§lSHOP OPENED", sunflowers),
        ),
    ) { lines -> blocks(Compact(), lines) }

    @TestFactory
    fun `each kind of level has its name`() = table(
        Case(
            "a collection",
            listOf(
                "  §6§lCOLLECTION LEVEL UP §eSlimeball §8VII➜§eVIII",
                "  §a§lREWARDS",
                "    §7§9Enchanted Slime Block §7Recipe",
                "    §7§8+§b4 SkyBlock XP",
                line,
            ),
            listOf("§bSlimeball collection 7 > 8§8: §9Enchanted Slime Block Recipe§8, §b+4 SkyBlock XP"),
        ),
        Case(
            "an attribute",
            listOf("  §b§lATTRIBUTE LEVEL UP", "  §6Magic Find §3VI", "  §a§lREWARDS", xp, line),
            listOf("§bMagic Find attribute 6§8: §b+1 SkyBlock XP"),
        ),
        Case(
            "attributes",
            listOf("  §b§lATTRIBUTE LEVEL UP", "  §6Bayou Hook §8I➜§3III", "  §6Echo of Resistance §3II", line),
            listOf("§bAttribute§8: §6Bayou Hook 1 > 3§8, §6Echo of Resistance 2"),
        ),
        Case(
            "SkyBlock",
            listOf(
                "§f                          §3§lSKYBLOCK LEVEL UP",
                "§f                             §bLevel §8210 ➡ §8[§b211§8]",
                "§f                                  §6§lREWARDS",
                "§f                                 §8+§c5§c\ue010 Health",
                line,
            ),
            listOf("§3§lSKYBLOCK LEVEL UP §8210 > §b211\n§c+5 Health"),
        ),
        Case(
            "the bestiary",
            listOf(
                "§f                         §6§lBESTIARY MILESTONE",
                "§f                                 §8CXIX§8➡§e§eCXXIV",
                "§f                                  §6§lREWARDS",
                "§f                               §8+§b5 SkyBlock XP",
                line,
            ),
            listOf("§bBestiary milestone 119 > 124§8: §b+5 SkyBlock XP"),
        ),
        Case(
            "a family of mobs",
            listOf("  §3§lBESTIARY FAMILY UNLOCKED §bScarecrow", line),
            listOf("§bBestiary family unlocked§8: §6Scarecrow"),
        ),
    ) { lines -> blocks(Compact(), lines) }

    @TestFactory
    fun `a stat keeps its name, and a slayer is a level too`() = table(
        Case(
            "a stat with the name of the skill",
            listOf(
                "  §b§lSKILL LEVEL UP §3Farming §8XX➜§3XXI",
                "  §a§lREWARDS",
                "   §8+§64 ☘ Farming Fortune",
                line,
            ),
            listOf("§b§lSKILL LEVEL UP §3Farming §820 > §321\n§6+4 ☘ Farming Fortune"),
        ),
        Case(
            "a slayer",
            listOf("  §a§lLVL UP! §5➜ §aWolf Slayer LVL 7", "  §a§lREWARDS", "    §8+§b25 SkyBlock XP", line),
            listOf("§a§lSLAYER LEVEL UP §aWolf §a7\n§b+25 SkyBlock XP"),
        ),
    ) { lines -> blocks(Compact(), lines) }

    /** The ladders end at 20 here. What nobody knows the end of stays quiet. */
    @TestFactory
    fun `the last step of a ladder is as loud as a skill`() = table(
        Case(
            "a crop",
            listOf("  §b§lGARDEN MILESTONE §3Wheat §8XIX➜§3XX", "  §a§lREWARDS", xp),
            "§b§lGARDEN MILESTONE §3Wheat §819 > §320§f, the last one\n§b+1 SkyBlock XP",
        ),
        Case(
            "a mob",
            listOf("       §6§lBESTIARY", "       §b§lBezal §7§8XIX §8➡§b §bXX"),
            "§6§lBESTIARY §bBezal §819 > §b20§f, the last one",
        ),
        Case(
            "the step before it",
            listOf("  §b§lGARDEN MILESTONE §3Wheat §8XVIII➜§3XIX", "  §a§lREWARDS", xp),
            "§bWheat milestone 18 > 19§8: §b+1 SkyBlock XP",
        ),
        Case(
            "one of two",
            listOf("  §b§lATTRIBUTE LEVEL UP", "  §6Bayou Hook §8XIX➜§3XX", "  §6Magic Find §3II"),
            "§b§lATTRIBUTE LEVEL UP\n§6Bayou Hook 19 > 20, the last one§8, §6Magic Find 2",
        ),
        Case(
            "a collection",
            listOf("  §6§lCOLLECTION LEVEL UP §eSlimeball §8XIX➜§eXX", "  §a§lREWARDS", xp),
            "§bSlimeball collection 19 > 20§8: §b+1 SkyBlock XP",
        ),
    ) { lines ->
        val levels = Levels { title, _ -> 20.takeIf { title != "COLLECTION LEVEL UP" } }
        lines.forEach(levels::read)
        levels.late(isOver = true)?.line?.text
    }

    @Test
    fun `a level up keeps its Roman numerals when you want them`() {
        RomanLevels.isNumber = false
        val block =
            listOf(
                "  §6§lCOLLECTION LEVEL UP §eSlimeball §8VII➜§eVIII",
                "  §a§lREWARDS",
                "    §7§8+§b4 SkyBlock XP",
                line,
            )
        assertEquals(listOf("§bSlimeball collection VII > VIII§8: §b+4 SkyBlock XP"), blocks(Compact(), block))
    }

    @Test
    fun `a level up shows as you want it`() {
        val block = sunflower.take(2)
        assertEquals(block, blocks(Compact { Show.FULL }, block))
        assertEquals(emptyList(), blocks(Compact { Show.HIDDEN }, sunflower + worm))
        assertEquals(listOf(TOAST + sunflowers, TOAST + worms), blocks(Compact { Show.TOAST }, sunflower + worm + line))
    }

    private val run = listOf(
        "§f                        §cThe Catacombs §8- §eEntrance",
        "§f                 Team Score: §a206 §f(§eB§f) §d§l(NEW RECORD!)",
        "§f                  §c☠ §eDefeated §cThe Watcher §ein §a08m 50s",
        "§f                             §6> §e§lEXTRA STATS §6<",
        "§f                       §8+§3237 Catacombs Experience",
        "§f                       §8+§3231.4 Berserk Experience",
        "§f                 §8+§357.9 Mage Experience §b(Team Bonus)",
        line,
    )

    @TestFactory
    fun `the end of a dungeon is one line`() = table(
        Case("as recorded", run, listOf(OVER)),
        Case("asked for again, it is all there", run + run, listOf(OVER) + run.dropLast(1)),
        Case("without its divider", run.dropLast(1), listOf(OVER)),
        Case(
            "a floor of the Master Mode",
            listOf(
                "§f               §cMaster Mode The Catacombs §8- §eFloor V",
                "§f                 Team Score: §a300 §f(§6S+§f)",
                line,
            ),
            listOf("§c§lMaster Floor V §f300 S+ §8- §bstats"),
        ),
        Case("a form that nobody knows", run.take(1) + line, run.take(1) + line),
    ) { blocks(Compact(), it) }

    /** What stands in the chat at the end. A block with another form is there as it came. */
    private fun blocks(reader: Compact, lines: List<String>): List<String> {
        val seen = ArrayList<String>()
        val held = ArrayList<String>()

        fun put(result: Compact.Result?, line: String) {
            if (result is Compact.Hold) held += line
            if (result is Compact.End) {
                if (result.line == null) seen += held + listOf(line).filterNot { result.isNext || it.isEmpty() }
                held.clear()
                if (result.isNext) held += line
            }
            (if (result == null) line else said(result)?.takeIf { it != HIDE })?.let { seen += it }
        }
        for (line in lines) put(reader.read(line), line)
        generateSequence { reader.late(isOver = true) }.forEach { put(it, "") }
        return seen
    }

    /** The words that Hypixel sends, without the names of players. Each result is what stands in the chat at the end. */
    @TestFactory
    fun `rewards add up in one line for each word`() = table(
        Case(
            "four finds of ruby, one of them four times",
            pristine(11) + pristine(26) + "§aYou equipped §bGemstone Mining§a!" + pristine(14) + pristine(14) +
                pristine(14) + pristine(14) + pristine(13),
            listOf("§aYou equipped §bGemstone Mining§a!", "§dPristine §7x7§8: §aFlawed Ruby §7x106"),
        ),
        Case(
            "frozen treasure",
            List(3) { "§3§lFROZEN TREASURE! §fYou found §aIce Bait§f!" } +
                List(2) { "§3§lFROZEN TREASURE! §fYou found §9Enchanted Ice§f!" } +
                List(6) { "§3§lFROZEN TREASURE! §fYou found §fWhite Gift§f!" },
            listOf("§3Frozen treasure §7x11§8: §9Enchanted Ice §7x2§8, §aIce Bait §7x3§8, §fWhite Gift §7x6"),
        ),
        Case(
            "compact",
            List(2) { "§b§lCOMPACT! §fYou found an §aEnchanted Hard Stone§f!" } +
                "§b§lCOMPACT! §fYou found an §9Enchanted Mithril§f!",
            listOf("§bCompact §7x3§8: §9Enchanted Mithril§8, §aEnchanted Hard Stone §7x2"),
        ),
        Case(
            "a can of worms",
            listOf(
                "§2§lWORMS! §fYour §aCan of Worms §fcontained §aFish Bait §8x16§f!",
                "§2§lWORMS! §fYour §aCan of Worms §fcontained §31,000 Fishing Skill Exp§f!",
            ),
            listOf("§2Worms §7x2§8: §aFish Bait §7x16§8, §f+1,000 Fishing XP"),
        ),
        Case(
            "loot share leaves the player out",
            listOf(
                "§e§lLOOT SHARE! §fYou received a §6Titanoboa Shard §ffor assisting §bSomebody§f!",
                "§e§lLOOT SHARE! §fYou received §62 Titanoboa Shards §ffor assisting §bSomebody§f!",
            ),
            listOf("§eLoot share §7x2§8: §6Titanoboa Shard §7x3"),
        ),
        Case(
            "one and more north stars",
            listOf("§5§lEXTRA! §d+1 North Star", "§5§lEXTRA! §d+5 North Stars"),
            listOf("§5Extra §7x2§8: §dNorth Star §7x6"),
        ),
        Case(
            "a grubber",
            listOf("§2§lGRUB! §aYou received §2381 ᠅ Mithril Powder §afrom killing a §2Mithril Grubber§a!"),
            listOf("§2Grub§8: §fMithril Powder §7x381"),
        ),
        Case(
            "an egg",
            listOf("§d§lHOPPITY'S HUNT §dYou found a §9Hitman Egg§d!"),
            listOf("§dHoppity's hunt§8: §9Hitman Egg"),
        ),
        Case(
            "a box with several things",
            listOf(
                "§d§lWOW! §eYou found §a1x §aBusted Belt Buckle§e, §a1x §aOld Leather Boot§e, and §a3x §aRusty Coin " +
                    "§einside the box!",
            ),
            listOf("§dWow§8: §aRusty Coin §7x3§8, §aBusted Belt Buckle§8, §aOld Leather Boot"),
        ),
        same("a portal", "§b§lWOW! §aYou found a §bGlacite Mineshaft §aportal!"),
        same("a drop", "§6§lRARE DROP! §9Goblin Omelette §b(+212% ✯ Magic Find)"),
        same("a charm", "§b§lCHARM! §7You charmed the §cGlacite Walker §7and received §a1 §9Glacite Walker Shard§7!"),
        same("a gift of another", "§f§lCOMMON! §6+2,000 Coins §egift with §7Somebody§e!"),
        same("a loot share without a thing", "§e§lLOOT SHARE §fYou received loot for assisting §bSomebody§f!"),
        same("a person", "§8[§b201§8] §b[MVP§c+§b] Stranger§f: PRISTINE! You found Flawed Ruby Gemstone x11!"),
    ) { lines -> Compact({ true }).let { chat(it, lines) } }

    /** The count of this island when something knows it, else how many you found. */
    @TestFactory
    fun `a found soul is one line with its count once`() = table(
        Case("one", null to listOf(SOUL, TIA), listOf("§dFairy Soul", TIA)),
        Case("three", null to listOf(SOUL, TIA, SOUL, TIA, SOUL, TIA), listOf(TIA, "§dFairy Soul §7x3")),
        Case("the island", "13/80" to listOf(SOUL, TIA, SOUL), listOf(TIA, "§dFairy Soul§8: §f13/80")),
        Case("another sort", null to listOf(SOUL, SOUL, ENIGMA), listOf("§dFairy Soul §7x2", "§dEnigma Soul")),
        Case("a person", null to listOf("§b[MVP§c+§b] Stranger§f: SOUL! You found a Fairy Soul!"), null),
    ) { (count, lines) ->
        chat(Compact(adds = { true }, souls = { count }), lines).takeIf { it != lines }
    }

    @Test
    fun `souls of another island are counted from one`() {
        val reader = Compact(adds = { true })
        reader.arrived("Hub")
        assertEquals(listOf("§dFairy Soul §7x2"), chat(reader, listOf(SOUL, SOUL)))
        reader.arrived("The End")
        assertEquals(listOf("§dFairy Soul"), chat(reader, listOf(SOUL)))
    }

    /** Hypixel says it again and again. Items and materials are two stashes. */
    @TestFactory
    fun `a stash has one line, the last`() = table(
        Case(
            "materials three times, and items",
            listOf(
                "§f                 §7You have §34,415 §7materials stashed away!",
                "§f                 §7You have §312 §7items stashed away!",
                "§f                 §7You have §331,828 §7materials stashed away!",
                "§f                 §7You have §331,828 §7materials stashed away!",
            ),
            listOf(
                "§e§lStash§8: §fitems §7x12 §8- §bpick up",
                "§e§lStash§8: §fmaterials §7x31,828 §8- §bpick up",
            ),
        ),
        Case(
            "a full inventory, twice",
            List(2) {
                "§eOne or more items didn't fit in your inventory and were added to your material stash! " +
                    "§eClick here to pick them up!"
            },
            listOf("§e§lInventory full§8: §fsent to the material stash §8- §bpick up"),
        ),
    ) { lines -> chat(Compact(), lines) }

    @TestFactory
    fun `an ability that is not ready is one line, the last`() = table(
        Case(
            "a pickaxe, second by second",
            listOf(48, 47, 46).map { "§cYour Pickaxe ability is on cooldown for ${it}s." },
            listOf("§cYour Pickaxe ability is on cooldown for 46s."),
        ),
        Case(
            "a player who says it",
            List(2) { "§8[§b201§8] §7Stranger§7: Your Pickaxe ability is on cooldown for ${it}s." },
            List(2) { "§8[§b201§8] §7Stranger§7: Your Pickaxe ability is on cooldown for ${it}s." },
        ),
    ) { lines -> chat(Compact(), lines) }

    private fun pristine(count: Int) =
        listOf("§d§lPRISTINE! §fYou found §a\uE010 Flawed Ruby Gemstone §8x$count§f!")

    private fun same(name: String, line: String) = Case(name, listOf(line, line), listOf(line, line))

    /** What stands in the chat after all [lines]. A line may have a hover behind a `|`. */
    private fun chat(reader: Compact, lines: List<String>): List<String> {
        val out = ArrayList<Pair<String, String>>()
        val held = ArrayList<String>()

        fun put(result: Compact.Result?, line: String) {
            if (result is Compact.Hold) held += line
            if (result is Compact.End) {
                if (result.line == null) held.forEach { out += "" to it }
                held.clear()
            }
            val text = said(result) ?: line
            if (text == HIDE || text.isEmpty()) return
            val key = result?.key.orEmpty()
            val isNew = key.isEmpty() || (result as? Compact.Sum)?.isAgain == false
            if (!isNew) out.removeAll { it.first == key }
            out += key to text.removePrefix(AGAIN)
        }
        lines.forEach { line -> put(reader.read(line.substringBefore("|")) { line.substringAfter("|", "") }, line) }
        generateSequence { reader.late(isOver = true) }.forEach { put(it, "") }
        return out.map { it.second }
    }

    private val green = "§2§l" + "▬".repeat(64)
    private val head = "§f                                 §2§lTREE GIFT"
    private val helped = "§f                 §7You helped cut §a100% §7of the §aFig Tree§7."
    private val bonus = listOf(
        "§f                                §d§lBONUS GIFT",
        "§f                          §7§aStretching Sticks §8(§a10%§8)",
    )
    private val creature = "§f                     §7A §dPhanpyre §7fell from the Tree!"

    private fun gained(essence: Int, xp: Int) = "§f                       §e+5 rewards gained! §8(hover)|" +
        "§2Forest Essence§8 x$essence\n§3Foraging Experience §8x$xp\n§aHOTF Experience §8x20\n" +
        "§aTender Wood §8x3\n§3Forest Whispers §8x100"

    /** Whole blocks as they are recorded; what a tree gave stands in the hover. */
    @TestFactory
    fun `tree gifts add up, and a creature keeps its line`() = table(
        Case(
            "two gifts, one with a bonus and a creature",
            listOf(green, head, helped, gained(4, 200)) + bonus + listOf(creature, green, green, head, helped) +
                listOf(gained(6, 300), green),
            listOf(
                creature,
                "§a§lTree gifts §7x2§8: §aTender Wood §7x6§8, §aStretching Sticks§8, §f+500 Foraging XP§8, " +
                    "§fForest Whispers §7x200§8, §f+40 HOTF XP§8, §fForest Essence §7x10",
            ),
        ),
        Case(
            "no reward",
            listOf(green, head, helped, "§f                            §e+0 rewards gained!", green),
            emptyList(),
        ),
        Case(
            "a hover that has less than the line says",
            listOf(
                green,
                head,
                helped,
                "§f                       §e+5 rewards gained! §8(hover)|§2Forest Essence§8 x4",
                green,
            ),
            listOf("§f                       §e+5 rewards gained! §8(hover)|§2Forest Essence§8 x4"),
        ),
        Case(
            "a find between, and no divider",
            listOf(green, head, helped, gained(4, 200)) + pristine(2),
            listOf(
                "§dPristine§8: §aFlawed Ruby §7x2",
                "§a§lTree gift§8: §aTender Wood §7x3§8, §f+200 Foraging XP§8, §fForest Whispers §7x100§8, " +
                    "§f+20 HOTF XP§8, §fForest Essence §7x4",
            ),
        ),
    ) { lines -> chat(Compact({ true }), lines) }

    private val aqua = "§a§l" + "▬".repeat(64)
    private val mining = "§f                                 §7Mining Event"
    private val heading = "§f                                   Rewards"

    private val gourmand = listOf(
        aqua,
        "§f                      §b§lMITHRIL GOURMAND ENDED!",
        mining,
        "§f         §aDon Expresso has eaten enough Mithril. Good job!",
        "§f           §a§lBONUS! §fYou gave Don Expresso 551/10 Mithril!",
        heading,
        "§f                        §8+§325,000 Mining Experience",
        "§f                          §8+§2119,560 Mithril Powder",
        "§f                    §8+§fEnchanted Book (§d§lFlowstate I§f)",
        "§f                          §8+§aDwarven O's Ore Oats",
        aqua,
    )

    /** All forms that were recorded; the numbers are other ones. */
    @TestFactory
    fun `the end of an event is one line with what you got`() = table(
        Case(
            "gourmand",
            gourmand,
            listOf(
                "§e§lMithril gourmand over§8: §dFlowstate I§8, §aDwarven O's Ore Oats§8, " +
                    "§fMithril Powder §7x119,560§8, §f+25,000 Mining XP",
            ),
        ),
        Case(
            "a raffle with its winners",
            listOf(
                aqua,
                "§f                              §6§lRAFFLE ENDED!",
                mining,
                "§f                                Lucky Winners",
                "§f                             §b[MVP§c+§b] Somebody§f",
                "§f             §a§lCOOL! §fYou personally collected §a68 §ftickets!",
                heading,
                "§f                        §8+§320,000 Mining Experience",
                "§f                            §8+§aDwarven Treasure",
                aqua,
            ),
            listOf("§e§lRaffle over§8: §aDwarven Treasure§8, §f+20,000 Mining XP"),
        ),
        Case(
            "you took no part",
            listOf(
                aqua,
                "§f                              §6§lRAFFLE ENDED!",
                mining,
                "§f                          §cYou didn't participate...",
                aqua,
            ),
            listOf("§e§lRaffle over"),
        ),
        Case(
            "twice the powder, without a divider",
            listOf(
                "§f                           §b§l2X POWDER ENDED!",
                "§f                           §7Passive Active Event",
                "§f   Powder amount is back to normal, but there will be another",
                "§f                                 event soon!",
            ),
            listOf("§e§l2x powder over"),
        ),
        Case(
            "a line that nobody knows, below the rewards",
            listOf(
                "§f                              §6§lRAFFLE ENDED!",
                mining,
                heading,
                "§f                            §8+§aDwarven Treasure",
                "§f                            §eand a surprise",
                aqua,
            ),
            listOf(
                "§f                              §6§lRAFFLE ENDED!",
                mining,
                heading,
                "§f                            §8+§aDwarven Treasure",
                "§f                            §eand a surprise",
                aqua,
            ),
        ),
        Case(
            "something else between",
            listOf(
                "§f                              §6§lRAFFLE ENDED!",
                mining,
                heading,
                "§f                            §8+§aDwarven Treasure",
                "§6Pickobulus §ais now available!",
            ),
            listOf("§6Pickobulus §ais now available!", "§e§lRaffle over§8: §aDwarven Treasure"),
        ),
    ) { lines -> chat(Compact(), lines) }

    @Test
    fun `a kind that you want whole or gone is not added up`() {
        val compact = "§b§lCOMPACT! §fYou found an §aEnchanted Hard Stone§f!"
        assertEquals(null, Compact({ true }) { Show.FULL }.read(compact))
        assertEquals(HIDE, said(Compact({ true }) { Show.HIDDEN }.read(compact)))
        assertEquals(
            "§bCOMPACT! §fYou found an §aEnchanted Hard Stone§f!",
            said(Compact().read(compact)),
        )
    }

    @Test
    fun `no reward vanishes when the divider does not come`() {
        var now = 0L
        val cut = second.dropLast(1)

        fun loot(adds: Boolean = false, lines: List<String> = cut) =
            Loot { now }.also { loot -> lines.forEach { loot.read(it, adds) } }
        // Nothing while more may come, then the line once.
        val slow = loot()
        assertEquals(null, slow.late())
        now += 1001
        assertEquals(small, said(slow.late()))
        assertEquals(null, slow.late())
        // Another line, a new chest and another world do not wait. The other line stays.
        val other = loot()
        assertEquals(null, other.read("§cThere are blocks in the way!", false))
        assertEquals(small, other.late()?.line?.text)
        val next = loot(lines = cut + first.drop(1))
        assertEquals(small, next.late()?.line?.text)
        assertEquals(null, next.late())
        assertEquals(small, loot().late(isOver = true)?.line?.text)
        // Rewards that come after the other line are not hidden.
        assertEquals(null, loot(lines = cut + "§cThere are blocks in the way!").read("    §aOil Barrel", false))
        // Doubled is told in the same line, also when that one is late.
        val twice = loot(lines = cut + "§cThere are blocks in the way!")
        assertEquals("$small §8- §2doubled", said(twice.read(doubled, false)))
        assertEquals(null, twice.late())
        // One sum has the things of both, whether the first was told or not.
        val sum = loot(adds = true, lines = cut + second.drop(1).dropLast(1))
        val both = "§6§lChests §7x2§8: §aSludge Juice §7x10§8, §fRough Amethyst §7x96"
        assertEquals(both, said(sum.read(divider, true)))
        assertEquals(null, sum.late())
        // A head without a thing says nothing.
        assertEquals(null, loot(lines = second.take(3)).late(isOver = true))
    }

    @Test
    fun `a chest that stops in the middle is still one chest`() {
        var now = 0L
        val loot = Loot { now }
        second.take(4).forEach { loot.read(it, true) }
        now += 3_000
        assertEquals("§6§lChest§8: §fRough Amethyst §7x48", said(loot.late()))
        assertEquals(HIDE, said(loot.read(second[4], true)))
        assertEquals(AGAIN + small, said(loot.read(second[5], true)))
        // After another line, or much later, such lines belong to something else.
        val other = "§cThere are blocks in the way!"
        for ((line, wait) in listOf(other to 3_000L, null to 11_000L)) {
            second.take(4).forEach { loot.read(it, true) }
            line?.let { loot.read(it, true) }
            now += wait
            loot.late()
            assertEquals(null, loot.read(second[4], true))
        }
    }

    /** Recorded on 29 December 2026: one press reaches the chest twice, so this comes 1 ms after its rewards. */
    @Test
    fun `a chest that you just opened does not say that it is empty`() {
        var now = 0L
        val loot = Loot { now }
        val looted = "§cThis chest has already been looted."
        assertEquals(null, loot.read(looted, true))
        second.dropLast(1).forEach { loot.read(it, true) }
        assertEquals(HIDE, said(loot.read(looted, true)))
        // It does not end the chest that it stands in.
        assertEquals(small, said(loot.read(divider, true)))
        now += 1_001
        assertEquals(null, loot.read(looted, true))
    }

    private val mall = listOf(
        "§bNew day! §eYour §2Sky Mall §ebuff changed!",
        "§eNew buff§r: §fGain §6+100 Mining Speed§f.",
        "§8You can disable this messaging by toggling Sky Mall in your /hotm!",
    )
    private val lottery =
        listOf("§bNew day! §eYour §2Lottery §ebuff changed!", "§eNew buff§r: §fGain §6+50 Fig Fortune§f.")

    /** You go from island to island; the buffs change on the first one. */
    @TestFactory
    fun `a buff of the day shows where it counts, and once`() = table(
        Case("in the mines", listOf("Dwarven Mines", "Hub", "Crystal Hollows"), listOf(MALL)),
        Case("in the woods", listOf("Moonglade Marsh", "Hub", "The Park"), listOf(LOTTERY)),
        Case("on neither", listOf("Private Island", "Hub"), emptyList()),
        Case("the mines later", listOf("Hub", "", "Crystal Hollows", "Hub", "Dwarven Mines"), listOf(MALL)),
        Case("both later", listOf("Hub", "Torrhus Canyon", "Mineshaft"), listOf(LOTTERY, MALL)),
        Case("before the island is known", listOf("", "Dwarven Mines"), listOf(MALL)),
    ) { islands ->
        var island = islands[0]
        val reader = Compact(island = { island })
        chat(reader, mall + lottery) + islands.drop(1).flatMap {
            island = it
            reader.arrived(it).map(::said)
        }
    }

    @TestFactory
    fun `a buff of the day keeps your setting for it`() = table(
        Case("everywhere", null to Show.AUTO, listOf(MALL, LOTTERY)),
        Case("whole", "Dwarven Mines" to Show.FULL, mall.take(2)),
        Case("whole everywhere", null to Show.FULL, mall.take(2) + lottery),
        Case("never", "Dwarven Mines" to Show.HIDDEN, emptyList()),
    ) { (island, show) -> chat(Compact(island = { island }) { show }, mall + lottery) }

    private val done = "§a§lMITHRIL MINER §eCommission Complete! Visit the King to claim your rewards!"

    /** The divider before the head is hidden by its own setting, and so is the one behind it when the block is whole. */
    @TestFactory
    fun `a commission and the end of an event show as you want it`() = table(
        Case("full", Show.FULL, listOf(done) + gourmand.drop(1).dropLast(1)),
        Case(
            "small",
            Show.AUTO,
            listOf(
                "§9§lCommission done§8: §fMithril Miner §8- §bclaim",
                "§e§lMithril gourmand over§8: §dFlowstate I§8, §aDwarven O's Ore Oats§8, " +
                    "§fMithril Powder §7x119,560§8, §f+25,000 Mining XP",
            ),
        ),
        Case("hidden", Show.HIDDEN, emptyList()),
        Case(
            "as a toast, which takes no click",
            Show.TOAST,
            listOf(
                TOAST + "§9Commission done§8: §fMithril Miner",
                TOAST + "§eMithril gourmand over§8: §dFlowstate I§8, §aDwarven O's Ore Oats§8, " +
                    "§fMithril Powder §7x119,560§8, §f+25,000 Mining XP",
            ),
        ),
    ) { show ->
        val topics = setOf(Topic.COMMISSIONS, Topic.EVENTS)
        val lines = listOf(done) + gourmand
        val cut = chat(Compact { if (it in topics) show else it.default }, lines.dropLast(1))
        chat(
            Compact {
                if (it in
                    topics
                ) {
                    show
                } else {
                    it.default
                }
            },
            lines,
        ).also { assertEquals(it, cut, "without a divider") }
    }

    @TestFactory
    fun `a toast says what the small line says`() = table(
        Case("only smaller", SACKS, TOAST + SACKS),
        Case(
            "a line of ours",
            "§f                 §7You have §31,361 §7materials stashed away!",
            TOAST + "§eStash§8: §fmaterials §7x1,361",
        ),
        Case("what no setting is about", "§aYou are AFK", null),
    ) { line -> said(Compact { Show.TOAST }.read(line)) }

    /** After the samples of CompactJacobClaim in SkyHanni. */
    private val contests = listOf(
        "§f  §r§6§lFARMING CONTEST REWARDS CLAIMED",
        "§f   §r§7» §aSunflower §7Contest on Autumn 31st, Year 472",
        "§f   §r§7» §aMelon Slice §7Contest on Early Spring 17th, Year 473",
        "§f  §r§a§lREWARDS",
        "§f    §r§aJacob's Ticket §8x271",
        "§f    §r§81x §9Turbo-Cacti I Book",
        "§f    §r§8+§68 gold medals",
        "§f    §r§6Overclocker 3000 §8x4",
        "§f    §r§8+§b2,293 Bits",
    )
    private val claimed = "§e§lContest rewards §7x2§8: §bBits §7x2,293§8, §6gold medals §7x8§8, " +
        "§6Overclocker 3000 §7x4§8, §9Turbo-Cacti I Book§8, §aJacob's Ticket §7x271"

    @TestFactory
    fun `the rewards of all contests are one line`() = table(
        Case("small", Show.AUTO to contests, listOf(claimed)),
        Case("a toast", Show.TOAST to contests, listOf(TOAST + claimed.replace("§l", ""))),
        Case("whole", Show.FULL to contests, contests),
        Case("gone", Show.HIDDEN to contests, emptyList()),
        Case("with something else between", Show.AUTO to contests + "§aYou are AFK", listOf("§aYou are AFK", claimed)),
        Case("no reward that we know", Show.AUTO to contests.take(4), contests.take(4)),
    ) { (show, lines) -> chat(Compact { if (it == Topic.REWARDS) show else it.default }, lines) }

    private val rockmite = "§a§lCAPTURE! §7You caught a §6§lSPARKLING §9Rockmite§7 and received a " +
        "§5Rainbow Feather§7 and 20x §9Rockmite Shard§7!"
    private val shared = "§e§lLOOT SHARE! §7You received a §aHoneybug Shard§7 from §bSomebody§7 " +
        "catching a §aHoneybug§7!"

    /** After the samples of CompactSafariFeature in Noba. */
    @TestFactory
    fun `a catch in the Safari is the shards that it gave`() = table(
        Case("as it is at first", Show.FULL to rockmite, null),
        Case("a rare one", Show.AUTO to rockmite, "§dCaptured§8: §5Rainbow Feather§8, §9Rockmite Shard §7x20"),
        Case("of another player", Show.AUTO to shared, "§dLoot share§8: §aHoneybug Shard §8- §7§ofrom Somebody"),
        Case("a toast", Show.TOAST to shared, TOAST + "§dLoot share§8: §aHoneybug Shard §8- §7§ofrom Somebody"),
        Case("gone", Show.HIDDEN to shared, HIDE),
    ) { (show, line) -> said(Compact { if (it == Topic.SAFARI) show else it.default }.read(line)) }

    private companion object {
        const val OVER = "§c§lEntrance §f206 B in 08m 50s§8, §dnew record\n" +
            "§f+237 Catacombs XP§8, §f+231 Berserk XP§8, §f+58 Mage XP §8- §bstats"
        const val TOAST = "toast: "
        const val REWARD = "§e§lUnclaimed event reward§8: §f1 §8- §bclaim"
        val EVENT_REWARD = listOf(
            "§f                  §7You have §a1 §7unclaimed event reward!",
            "§f                     §6§l>>> §6§lCLICK HERE§e to claim! §6§l<<<",
            "§f       §cEvent rewards are deleted after 10 SkyBlock years!",
        )
        val WATCHDOG = listOf(
            "§4[WATCHDOG ANNOUNCEMENT]",
            "§fWatchdog has banned §c§l3,318§f players in the last 7 days.",
            "§fStaff have banned an additional §c§l7,624§f in the last 7 days.",
            "§cBlacklisted modifications are a bannable offense!",
        )
        const val MALL = "§2§lSky Mall§8: §fGain +100 Mining Speed"
        const val LOTTERY = "§2§lLottery§8: §fGain +50 Fig Fortune"
        const val HIDE = "hidden"
        const val AGAIN = "again: "
        const val AD = "§6§lHOLIDAYS! §bTemporarily earn §a30% §bmore skill AND dungeon experience!"
        const val SOUL = "§d§lSOUL! §fYou found a §dFairy Soul§f!"
        const val ENIGMA = "§5§lSOUL! §fYou unlocked an §5Enigma Soul§f!"
        const val TIA = "§7Talk to §dTia the Fairy §7in §bWilderness §7to learn about how souls work!"
        const val SACKS = "§6[Sacks] §a+1,345§e items§e, §c-1,280§e items§e.§8 (Last 11s.)"
    }
}
