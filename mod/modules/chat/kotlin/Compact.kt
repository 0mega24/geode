package dev.omega24.geode.module.chat

/**
 * What becomes of the messages that Hypixel sends again and again. [Hide] and [Short] both leave the message
 * whole for the rest of Geode. Patterns that other mods have too are from SkyHanni's ChatFilter (LGPL-2.1)
 * and Skyblocker's chat filters (LGPL-3.0); the rest is from recorded chat.
 */
class Compact {
    sealed interface Result

    data object Hide : Result

    /** One small line in its place, with `§` colours. */
    data class Short(val text: String) : Result

    // "New day! Your Lottery buff changed!" comes first and the buff itself in the next message.
    private var buff = "Buff"

    /** Null when the message stays as it is. [coded] has `§` colours. */
    fun read(coded: String): Result? {
        val plain = coded.replace(CODE, "").trim()
        if (plain.isEmpty() || NEWS.any { it.matches(plain) }) return Hide
        NEW_DAY.find(plain)?.let {
            buff = it.groupValues[1]
            return Hide
        }
        NEW_BUFF.find(plain)?.let { return Short("§2$buff: §f${it.groupValues[1]}") }
        STASHED.find(plain)?.let {
            val (count, kind) = it.destructured
            return Short("§7Stash: §3$count $kind §8- §bpick up")
        }
        TO_STASH.find(plain)?.let {
            return Short("§eInventory full, sent to the ${it.groupValues[1]} stash §8- §bpick up")
        }
        BESTIARY.find(plain)?.let { return Short("§7Bestiary: §3${it.groupValues[1]} milestones §8- §6claim") }
        DELIVERIES.find(plain)?.let { return Short("§6Jerry: §e${it.groupValues[1]} deliveries §8- §6claim") }
        if ("FIRE SALE" in plain) return fireSale(coded)
        if (SMALL.any { it.containsMatchIn(plain) }) return Short(coded.trim().replace(BOLD, ""))
        return null
    }

    private fun fireSale(coded: String): Result? {
        val items = SALE_ITEM.findAll(coded).map { it.groupValues[1].trim() }.toList()
        val left = SALE_TIME
            .find(coded.replace(CODE, ""))
            ?.groupValues
            ?.get(1)
            .orEmpty()
        if (items.isEmpty()) return null
        return Short("§cFire sale: ${items.joinToString("§7, ")} §8- §7${left.ifEmpty { "now" }} §8- §awarp")
    }

    private companion object {
        val CODE = Regex("§.")
        val BOLD = Regex("§l")
        val NEW_DAY = Regex("""^New day! Your (.+) (?:buff|perk) changed!$""")
        val NEW_BUFF = Regex("""^New buff: (.+?)\.?$""")
        val STASHED = Regex("""^You have ([\d,]+) (materials?|items?) stashed away!$""")
        val TO_STASH =
            Regex("""^One or more items didn't fit in your inventory and were added to your (\w+) stash!.*""")
        val BESTIARY = Regex("""^You have ([\d,]+) pending Bestiary Milestones? to be claimed!$""")
        val DELIVERIES = Regex("""^You have ([\d,]+) unclaimed deliver(?:y|ies)!""")
        val SALE_ITEM = Regex("""♨ ((?:§.)+[^§♨\n]+?) (?:§.)*\((?:§.)*[\d,]+ left""")
        val SALE_TIME = Regex("""in the next (\d+[dhm](?: \d+[dhm])*)""")

        /** Says nothing that you do not see yourself. */
        val NEWS =
            listOf(
                Regex("""^\(This totals [\d,]+ types? of (?:material|item)s? stashed!\)$"""),
                Regex("""^>>> CLICK HERE to (?:pick|claim) (?:them|it)(?: up)?! <<<$"""),
                Regex("""^You are playing on profile: .+"""),
                Regex("""^Profile ID: .+"""),
                Regex("""^(?:Warping|Finding player|Sending a visit request)\.\.\.$"""),
                Regex("""^(?:Sending to server|Request join for Hub|Request join for Dungeon Hub) .+"""),
                Regex("""^Warping you to your SkyBlock island\.\.\.$"""),
                Regex("""^Welcome to Hypixel SkyBlock!$"""),
                Regex("""^Latest update: SkyBlock .+"""),
                Regex("""^There are blocks in the way!$"""),
                Regex("""^This menu has been throttled! Please slow down\.\.\.$"""),
                Regex("""^[▬-]{20,}$"""),
            )

        /** Worth a look, but not a full line. */
        val SMALL =
            listOf(
                Regex("""^\[Sacks]"""),
                Regex("""^\+\d+ Kill Combo"""),
                Regex("""^Your Kill Combo has expired!"""),
                Regex("""^You earned [\d,]+ (?:Event EXP|GEXP)"""),
                Regex("""^This ability is on cooldown for """),
                Regex("""^COMPACT! """),
                Regex("""^Autopet equipped your """),
                Regex("""^You have [\d,]+ unclaimed """),
                Regex("""^Click here to view (?:it|them)!$"""),
                Regex("""^\S+(?: \S+)? (?:slid into|joined) the lobby!$"""),
            )
    }
}
