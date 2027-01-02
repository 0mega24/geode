package dev.omega24.geode.module.nucleus

import dev.omega24.geode.core.grouped
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.hud.Thing

/**
 * Your runs of the Crystal Nucleus on this profile and what they gave, after CrystalNucleusApi and
 * CrystalNucleusTracker of SkyHanni (LGPL-2.1), without coins. The session counts the runs of now.
 */
class Runs {
    private val file = ProfileFile("nucleus.json")
    private var isOpen = false

    /** [coded] is [plain] with its colours; [me] is your name. */
    fun read(plain: String, coded: String, me: String) {
        if (HEAD in plain) {
            isOpen = true
            file.raise(RUNS, RUNS, 1)
        } else if (BAL.find(plain)?.groupValues?.get(1) == me) {
            file.raise(LOOT, if ("§6Bal" in coded) "Legendary Bal" else "Epic Bal", 1)
        } else if (isOpen) {
            if (DIVIDER in plain) isOpen = false
            if (THING in plain && POWDER !in plain) Thing.read(coded)?.let { file.raise(LOOT, it.key, it.count) }
        }
    }

    /** A block that a world change cut in two. */
    fun close() {
        isOpen = false
    }

    fun list(): String {
        val runs = file.numbers(RUNS).firstOrNull()?.second ?: return "§7No runs yet"
        return listOfNotNull("§eRuns: §7${grouped(runs)}", file.line("Loot", LOOT)).joinToString("\n")
    }

    private companion object {
        const val RUNS = "runs"
        const val LOOT = "loot"
        const val POWDER = " Powder"
        val HEAD by HypixelValues.pattern("chat.nucleus_head")
        val BAL by HypixelValues.pattern("chat.bal")
        val THING by HypixelValues.pattern("chat.chest_thing")
        val DIVIDER = Regex("^▬{20,}$")
    }
}
