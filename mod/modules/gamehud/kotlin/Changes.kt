package dev.omega24.geode.module.gamehud

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.NowAndMax
import dev.omega24.geode.hud.Pulse.Change
import kotlin.math.abs

/** Finds changes of your health and mana between two action bars. */
class Changes {
    private var health: NowAndMax? = null
    private var mana: NowAndMax? = null

    /** The one that matters most, with its share of all that you have; null when none is [least] percent. */
    fun read(bar: ActionBar, least: Int): Pair<Change, Float>? {
        val health = change(this.health, bar.health)
        val mana = change(this.mana, bar.mana)
        this.health = bar.health ?: this.health
        this.mana = bar.mana ?: this.mana
        val from = least / 100f
        return when {
            health <= -from -> Change.DAMAGE to -health
            health >= from -> Change.HEALING to health
            abs(mana) >= from -> Change.MANA to abs(mana)
            else -> null
        }
    }

    fun leave() {
        health = null
        mana = null
    }

    /** Other armor changes the maximum, and that is neither damage nor healing. */
    private fun change(before: NowAndMax?, now: NowAndMax?) =
        if (before == null || now == null || before.max != now.max || now.max <= 0) {
            0f
        } else {
            (now.now - before.now) / now.max.toFloat()
        }
}
