package dev.omega24.geode.module.chat

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.Thing

/** `CRYSTAL FOUND (1/5)` and the line with its name as one; after CrystalNucleusChatFilter of SkyHanni (LGPL-2.1). */
class Crystals {
    /** Of the head whose crystal is still to come. */
    private var count: String? = null

    fun read(coded: String): Compact.Result? {
        val plain = coded.plain
        FOUND.find(plain)?.let {
            count = it.groupValues[1]
            return Compact.Hide
        }
        val which = count ?: return null
        if (CRYSTAL !in plain) return null
        count = null
        val crystal = Thing.read(coded) ?: return null
        return Compact.Own(ChatLine(About.NUCLEUS, "Crystal found", listOf(crystal), notes = listOf("§7$which of 5")))
    }

    private companion object {
        val FOUND by HypixelValues.pattern("chat.crystal_found")
        val CRYSTAL by HypixelValues.pattern("chat.crystal")
    }
}
