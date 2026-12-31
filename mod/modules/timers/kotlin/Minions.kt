package dev.omega24.geode.module.timers

import com.google.gson.Gson
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.Recipe
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Countdowns
import dev.omega24.geode.game.Due
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.StorageContents
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.EntityHitResult

/**
 * The minions that you have looked into, by the block they stand on, as SkyHanni does it (LGPL-2.1, MinionFeatures).
 * [part] is how full one is when you want to hear of it.
 */
class Minions(private val part: () -> Double) {
    private val file = ProfileFile("minions.json")
    private var open: String? = null
    private var isStale = true
    private var quiet = 0

    fun start(scope: Scope) = with(scope) {
        Menus.filled.listen(::look)
        StorageContents.changed.listen { isStale = true }
        Chats.heard.listen { message -> if (message.plain == "You picked up a minion!") open?.let(::forget) }
    }

    private fun look(menu: FilledMenu) {
        if (Boards.place.area != StorageContents.ISLAND) return
        val now = Dates.now()
        val seen = Minion.read(menu, now) ?: return
        // A cow of the minion may walk in between, but what you clicked is still the same.
        val stand = (Minecraft.getInstance().hitResult as? EntityHitResult)?.entity as? ArmorStand
        val at = stand?.blockPosition()?.run { "$x,$y,$z" } ?: open ?: return
        open = at
        val minion = seen.after(find(at))
        file.change { add(at, GSON.toJsonTree(minion)) }
        isStale = true
        val full = minion.fullAt(part())
        // You stand before it, so one that is full now is no news.
        if (full == null) {
            Countdowns.remove("$FULL.$at")
        } else {
            Countdowns.put(Due("$FULL.$at", minion.name, full, "/warp home").copy(isTold = full <= now))
        }
    }

    private fun find(at: String) = file.json[at]?.let { GSON.fromJson(it, Minion::class.java) }

    private fun forget(at: String) {
        file.change { remove(at) }
        Countdowns.remove("$FULL.$at")
        open = null
        isStale = true
    }

    /** Once a second. In a menu items are on their way, so it waits until that is closed. */
    fun check(now: Long) {
        val game = Minecraft.getInstance()
        if (game.gui.screen() != null) return
        tidy(game)
        val catalog = SkyItems.catalog ?: return
        // Nothing tells of what you pick up, so each minute has a look too.
        if (!isStale && ++quiet < 60) return
        isStale = false
        quiet = 0
        val ready = file.json
            .keySet()
            .mapNotNull(::find)
            .associateBy { it.next }
            .filterKeys { next ->
                val recipe = catalog.recipesFor(next).firstOrNull { it.kind == Recipe.RecipeKind.CRAFTING }
                val parts = recipe
                    ?.inputs
                    ?.filterNotNull()
                    ?.filter { "_GENERATOR_" !in it.id }
                    .orEmpty()
                parts.isNotEmpty() && parts.groupBy { it.id }.all { (id, same) ->
                    Owned.count(id) >= same.sumOf { it.count }
                }
            }
        for (due in Countdowns.all) {
            if (due.kind == UPGRADE &&
                due.id.drop(UPGRADE.length + 1) !in ready
            ) {
                Countdowns.remove(due.id)
            }
        }
        for ((next, minion) in ready) {
            val id = "$UPGRADE.$next"
            if (Countdowns.find(id) == null) Countdowns.put(Due(id, minion.name, now, "/warp home"))
        }
    }

    /** One that is no longer where it was, and near enough to be seen. */
    private fun tidy(game: Minecraft) {
        val player = game.player ?: return
        if (Boards.place.area != StorageContents.ISLAND) return
        val gone = file.json.keySet().filter { at ->
            val (x, y, z) = at.split(',').map(String::toInt)
            val block = BlockPos(x, y, z)
            block.closerToCenterThan(player.position(), NEAR) &&
                player.level().getEntitiesOfClass(ArmorStand::class.java, AABB(block)).isEmpty()
        }
        gone.forEach(::forget)
    }

    companion object {
        const val FULL = "full"
        const val UPGRADE = "upgrade"
        private const val NEAR = 16.0
        private val GSON = Gson()
    }
}
