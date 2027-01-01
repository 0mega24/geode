package dev.omega24.geode.test

import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** Menus with as much in them as they can have, which no recording has: a page has to have room for that too. */
object FullMenus {
    val all by lazy {
        mapOf(
            "(1/1) Pets" to pets(),
            "Cow Minion XI" to minion(),
            "Your Skills" to skills(),
            "Lumber Merchant" to shop(),
            "Accessory Bag Thaumaturgy" to powers(),
            "Anvil" to anvil(),
        )
    }

    /** Items of its own: one that a click takes is gone from the menu. */
    fun of(name: String) = all.getValue(name).mapValues { it.value.copy() }

    private const val NAMES =
        "Bal,Mithril Golem,Precursor Drone,Baby Yeti,Ender Dragon,Flying Fish,Rock,Snail,Silverfish,Armadillo," +
            "Mole,Ammonite,Owl,Reindeer,Bee,Grandma Wolf,Monkey,Squid,Tarantula,Frog," +
            "Tiger,Enderman,Chicken,Megalodon,Elephant,Ocelot,Guardian,Black Cat"
    private val PETS = NAMES.split(",")
    private const val POWERS =
        "Silky,Sweet,Warrior,Bloody,Shaded,Scorching,Healthy,Sighted,Itchy,Slender,Strong,Demonic,Hurtful," +
            "Bubba,Fortuitous,Pretty,Protected,Simple,Inspired,Ominous,Prepared,Commando,Disciplined,Strong Mind"
    private val RARITIES = listOf("LEGENDARY", "EPIC", "RARE", "MYTHIC")
    private const val WIDE = 7

    /** The slots of a chest without its edge. */
    private fun inner(i: Int) = 10 + i / WIDE * 9 + i % WIDE

    private fun pets() = PETS.indices.associate { i ->
        val level = maxOf(1, 100 - i * 4)
        val way = if (level == 100) "§b§lMAX LEVEL" else "§7Progress to Level ${level + 1}: §e${i * 3}.5%"
        val click = if (i == 2) "§cClick to despawn!" else "§eLeft-click to summon!"
        val name = "§7[Lvl $level] §6${PETS[i]}"
        inner(i) to item(Items.BONE, "PET", name, way, "", click, "", "§6§l${RARITIES[i % RARITIES.size]}")
    } + (48 to item(Items.ARROW, "", "§aGo Back"))

    private fun minion(): Map<Int, ItemStack> {
        val inside = ((21..25) + (30..34) + (39..43)).associateWith { ItemStack(Items.LEATHER, 64) }
        return inside + mapOf(
            3 to item(Items.REDSTONE_TORCH, "", "§aIdeal Layout"),
            4 to item(Items.COW_SPAWN_EGG, "", "§9Cow Minion XI", "§7Time Between Actions: §a13.6s"),
            5 to item(Items.GOLD_INGOT, "", "§aNext Tier"),
            10 to item(Items.PLAYER_HEAD, "SKIN", "§6Enchanted Lava Bucket Minion Skin"),
            19 to item(Items.LAVA_BUCKET, "FUEL", "§6Everburning Flame"),
            28 to item(Items.HOPPER, "SHIPPING", "§9Enchanted Hopper"),
            37 to item(Items.DISPENSER, "UP", "§9Super Compactor 3000"),
            46 to item(Items.DIAMOND, "UP", "§5Diamond Spreading"),
            48 to item(Items.CHEST, "", "§aCollect All"),
            50 to item(Items.DIAMOND, "", "§aQuick-Upgrade Minion", "§7You need §6348 §7more", "§7Enchanted Leather."),
            53 to item(Items.BEDROCK, "", "§aPickup Minion"),
        )
    }

    /** As Hypixel writes those past their highest level, and two that are not. */
    fun skillsPast() = listOf(
        Triple("Mining LX", "Max Skill level reached!", "239,732,210.4"),
        Triple("Taming L", "Progress to Level LI: 3,641.1%", "156,568,665.3/4.3M"),
        Triple("Foraging LIV", "Progress to Level LV: 146.5%", "8,055,582.9/5.5M"),
        Triple("Runecrafting XVII", "Progress to Level XVIII: 20.4%", "814.9/4k"),
        Triple("Carpentry XL", "Progress to Level XLI: 55%", "1,264,508.7/2.3M"),
    ).mapIndexed { i, (name, way, xp) ->
        inner(i) to
            item(Items.STONE_PICKAXE, "", "§a$name", "", "§7$way", "                 §6$xp", "", "§eClick to view!")
    }.toMap()

    private fun skills() = listOf(
        "Farming",
        "Mining",
        "Combat",
        "Foraging",
        "Fishing",
        "Enchanting",
        "Alchemy",
        "Carpentry",
        "Runecrafting",
        "Social",
        "Taming",
        "Hunting",
        "Dungeoneering",
    ).mapIndexed { i, name ->
        val icon = if (i % 2 == 0) Items.STONE_PICKAXE else Items.GOLDEN_HOE
        inner(i) to
            item(icon, "", "§a$name ${50 - i}", "§7Progress to Level ${51 - i}: §e${i * 7}.5%", "", "§eClick to view!")
    }.toMap() + (4 to item(Items.DIAMOND_SWORD, "", "§aYour Skills", "§7Skill Average: §640.1"))

    private fun shop(): Map<Int, ItemStack> {
        val costs =
            listOf("§6${5 * 7} Coins", "§625,000 Coins", "§342 Exp Levels", "§fEnchanted Oak Log §8x10", "§61 Coin")
        val woods = listOf("Oak", "Jungle", "Enchanted Dark Oak", "Birch")
        val things = listOf("Log", "Sapling", "Axe", "Carpentry Table").flatMap { thing -> woods.map { "$it $thing" } }
        return (0 until GOODS).associate { i ->
            val cost = costs[i % costs.size]
            inner(i) to
                item(Items.OAK_LOG, "LOG_$i", "§f${things[i % things.size]}", "§7Cost", cost, "", "§eClick to trade!")
        } + (49 to item(Items.HOPPER, "", "§aSell Item", "§7Click items in your inventory."))
    }

    private fun powers(): Map<Int, ItemStack> = POWERS
        .split(",")
        .mapIndexed { i, name ->
            val isChosen = i == 0
            inner(i) to item(
                if (isChosen) Items.STAINED_GLASS_PANE.lime() else Items.BONE,
                "",
                "§a$name",
                "§8Combat Stone",
                "",
                "§7Stats:",
                "§c+${12 + i} Ferocity",
                "§c+${20 + i} Strength",
                "§9+${30 + i} Crit Damage",
                "",
                "§7Unique Power Bonus:",
                "§f+5% Bonus Attack Speed",
                "",
                if (isChosen) "§aPower is selected!" else "§eClick to select power!",
            )
        }.toMap() + mapOf(
        48 to item(Items.ARROW, "", "§aGo Back"),
        49 to item(Items.BARRIER, "", "§cClose"),
        50 to item(Items.BOOK, "", "§aLearn Power From Stone"),
    )

    private fun anvil() = mapOf(
        13 to
            item(
                Items.DIAMOND_SWORD,
                "HYPERION",
                "§dHeroic Hyperion",
                "§9Sharpness VI",
                "§9Looting V",
                "",
                "§d§lMYTHIC",
            ),
        22 to item(Items.ANVIL, "", "§aCombine Items", "§7Combine the items.", "", "§7Cost", "§342 Exp Levels"),
        29 to item(Items.DIAMOND_SWORD, "HYPERION", "§dHeroic Hyperion", "", "§d§lMYTHIC"),
        33 to item(Items.ENCHANTED_BOOK, "ENCHANTED_BOOK", "§fEnchanted Book", "§9Sharpness VI"),
        49 to item(Items.BARRIER, "", "§cClose"),
    )

    /** As many as a shop can have and still be a list. */
    private const val GOODS = 16
}
