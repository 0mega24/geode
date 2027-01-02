package dev.omega24.geode.module.chat

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.Thing

/** One line for the souls of an island: how many you have there, or only how many you found when nobody knows that. */
class FoundSoul(private val count: () -> String?) {
    private var name = ""
    private var times = 0
    private var isHelpTold = false

    /** With [adds] it goes on with the line before. */
    fun read(plain: String, coded: String, adds: Boolean): Compact.Result? {
        if (HELP in plain) return if (isHelpTold) Compact.Hide else Compact.Short(coded).also { isHelpTold = true }
        val found = SOUL
            .find(plain)
            ?.groupValues
            ?.get(1) ?: return null
        if (found != name || !adds) left()
        name = found
        times++
        val have = count()
        val line =
            ChatLine(About.REWARD, name, listOfNotNull(have?.let(::Thing)), if (have == null) times else 1)
        return Compact.Sum(line, "soul", isAgain = times > 1)
    }

    /** The next one is on another island. */
    fun left() {
        times = 0
    }

    private companion object {
        val SOUL by HypixelValues.pattern("chat.soul")
        val HELP by HypixelValues.pattern("chat.soul_help")
    }
}
